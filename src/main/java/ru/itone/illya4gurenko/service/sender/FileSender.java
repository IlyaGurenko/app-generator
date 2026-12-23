package ru.itone.illya4gurenko.service.sender;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Интерфейс транспортной стратегии отправки сгенерированных файлов.
 * Позволяет взаимозаменяемо использовать gRPC, HTTP Multipart и HTTP Chunked.
 */
public interface FileSender {

    /**
     * Отправляет указанный локальный файл на заданный целевой адрес приёмника.
     */
    void sendFile(Path filePath, String targetUrl) throws IOException;
}
