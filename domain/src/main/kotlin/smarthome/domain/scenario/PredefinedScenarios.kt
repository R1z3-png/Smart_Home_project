package smarthome.domain.scenario

import smarthome.domain.device.DeviceUpdate
import smarthome.domain.device.Playback

/** Начальные сценарии дома. При первой миграции в базу добавляются отсутствующие определения с постоянными ID. */
val predefinedScenarios =
    listOf(
        Scenario(
            "39da94b6-e4eb-4637-99d1-1f30f42f9251",
            "Доброе утро",
            ScenarioType.PREDEFINED,
            listOf(
                ScenarioAction("lamp-1", DeviceUpdate(on = true, brightness = 80)),
                ScenarioAction("speaker-1", DeviceUpdate(on = true, volume = 25, playback = Playback.PLAYING)),
            ),
        ),
        Scenario(
            "fdb8cdf7-088b-4458-bb9c-9e45ab54f199",
            "Вечерний режим",
            ScenarioType.PREDEFINED,
            listOf(
                ScenarioAction("lamp-1", DeviceUpdate(on = true, brightness = 30)),
                ScenarioAction("tv-1", DeviceUpdate(on = true, volume = 20)),
            ),
        ),
        Scenario(
            "3af9aa19-362d-47f6-a6cb-f527ea0e5c70",
            "Уход из дома",
            ScenarioType.PREDEFINED,
            listOf("speaker-1", "tv-1", "lamp-1", "relay-1").map { id ->
                ScenarioAction(id, DeviceUpdate(on = false))
            },
        ),
    )
