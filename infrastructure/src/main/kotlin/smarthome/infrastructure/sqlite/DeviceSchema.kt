package smarthome.infrastructure.sqlite

import java.sql.Statement

/** Создаёт комнаты, устройства и таблицы состояний. Добавляет начальные записи и триггеры управления воспроизведением. */
internal fun initializeDeviceSchema(sql: Statement) {
    sql.execute("CREATE TABLE IF NOT EXISTS rooms (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL)")
    sql.execute("INSERT INTO rooms VALUES ('room-1', 'Гостиная') ON CONFLICT(id) DO NOTHING")

    sql.execute(
        """
        CREATE TABLE IF NOT EXISTS devices (
            id TEXT PRIMARY KEY NOT NULL,
            name TEXT NOT NULL,
            room_id TEXT NOT NULL REFERENCES rooms(id),
            type TEXT NOT NULL CHECK (type IN ('LIGHT', 'RELAY', 'TV', 'SPEAKER')),
            is_on INTEGER NOT NULL CHECK (is_on IN (0, 1)),
            UNIQUE (id, type)
        )
        """.trimIndent(),
    )
    createStateTable(sql, "light_state", "LIGHT", "brightness INTEGER NOT NULL CHECK (brightness BETWEEN 0 AND 100)")
    createStateTable(sql, "tv_state", "TV", "volume INTEGER NOT NULL CHECK (volume BETWEEN 0 AND 100)")
    createStateTable(
        sql,
        "speaker_state",
        "SPEAKER",
        "volume INTEGER NOT NULL CHECK (volume BETWEEN 0 AND 100), " +
            "playback TEXT NOT NULL CHECK (playback IN ('STOPPED', 'PLAYING', 'PAUSED'))",
    )

    for (event in listOf("INSERT", "UPDATE")) {
        sql.execute(
            """
            CREATE TRIGGER IF NOT EXISTS validate_speaker_$event BEFORE $event ON speaker_state
            WHEN NEW.playback <> 'STOPPED' AND (SELECT is_on FROM devices WHERE id = NEW.device_id) = 0
            BEGIN SELECT RAISE(ABORT, 'Playback requires power'); END
            """.trimIndent(),
        )
    }
    sql.execute(
        """
        CREATE TRIGGER IF NOT EXISTS stop_speaker AFTER UPDATE OF is_on ON devices
        WHEN NEW.type = 'SPEAKER' AND NEW.is_on = 0
        BEGIN UPDATE speaker_state SET playback = 'STOPPED' WHERE device_id = NEW.id; END
        """.trimIndent(),
    )

    sql.execute(
        """
        INSERT INTO devices(id,name,room_id,type,is_on) VALUES
            ('lamp-1','Лампа','room-1','LIGHT',0), ('relay-1','Реле','room-1','RELAY',0),
            ('tv-1','Телевизор','room-1','TV',0), ('speaker-1','Колонка','room-1','SPEAKER',0)
        ON CONFLICT(id) DO NOTHING
        """.trimIndent(),
    )
    sql.execute(
        "INSERT INTO light_state(device_id,brightness) SELECT id,100 FROM devices WHERE type='LIGHT' ON CONFLICT(device_id) DO NOTHING",
    )
    sql.execute("INSERT INTO tv_state(device_id,volume) SELECT id,0 FROM devices WHERE type='TV' ON CONFLICT(device_id) DO NOTHING")
    sql.execute(
        "INSERT INTO speaker_state(device_id,volume,playback) SELECT id,0,'STOPPED' FROM devices WHERE type='SPEAKER' ON CONFLICT(device_id) DO NOTHING",
    )
}

/** Составной внешний ключ разрешает хранить состояние только для устройства подходящего типа. */
private fun createStateTable(
    sql: Statement,
    table: String,
    type: String,
    fields: String,
) {
    sql.execute(
        """
        CREATE TABLE IF NOT EXISTS $table (
            device_id TEXT PRIMARY KEY NOT NULL,
            device_type TEXT GENERATED ALWAYS AS ('$type') VIRTUAL,
            $fields,
            FOREIGN KEY (device_id, device_type) REFERENCES devices(id,type) ON DELETE CASCADE
        )
        """.trimIndent(),
    )
}
