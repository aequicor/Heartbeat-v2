package io.github.aequicor.heartbeat.features.aienginefacade.api

public class AcpSessionPreferencesReadException(cause: Throwable) :
    Exception("Не удалось прочитать настройки ACP движка", cause)
