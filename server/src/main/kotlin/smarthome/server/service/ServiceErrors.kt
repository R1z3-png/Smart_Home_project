package smarthome.server.service

/** Ошибки прикладных операций. ApiErrors сопоставляет их с HTTP-статусами на границе API. */
class UnknownDevice : RuntimeException()

class UnknownSchedule : RuntimeException()

class UnknownScenario : RuntimeException()

class UnknownRun : RuntimeException()

class RunNotCancellable : RuntimeException()
