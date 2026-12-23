import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.itone.illya4gurenko.grpc.FileChunk;
import ru.itone.illya4gurenko.grpc.FileUploadServiceGrpc;
import ru.itone.illya4gurenko.grpc.UploadStatus;

import java.io.IOException;

/**
 * Вспомогательный встраиваемый gRPC-сервер для локальной отладки потокового приёма файлов.
 */
public class TestGrpcServer {

    private static final Logger log = LoggerFactory.getLogger(TestGrpcServer.class);

    /**
     * Запускает локальный gRPC-сервер на порту 9090 и ожидает завершения работы.
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        int port = 9090;

        Server server = ServerBuilder.forPort(port)
                .addService(new FileUploadServiceImpl())
                .build()
                .start();

        log.info("Test gRPC server started on port={}", port);

        server.awaitTermination();
    }

    /**
     * Реализация сгенерированного gRPC-сервиса приёма файлов.
     */
    static class FileUploadServiceImpl extends FileUploadServiceGrpc.FileUploadServiceImplBase {

        /**
         * Обрабатывает входящий клиентский поток чанков файла и возвращает итоговый статус загрузки.
         */
        @Override
        public StreamObserver<FileChunk> uploadFile(StreamObserver<UploadStatus> responseObserver) {
            return new StreamObserver<>() {
                private int totalBytes = 0;
                private String fileName = "";

                /**
                 * Принимает очередной чанк файла и обновляет счётчик полученных байт.
                 */
                @Override
                public void onNext(FileChunk chunk) {
                    totalBytes += chunk.getContent().size();
                    fileName = chunk.getFileName();
                    log.debug("Received file chunk size={} bytes for file={}", chunk.getContent().size(), fileName);
                }

                /**
                 * Фиксирует ошибку потоковой передачи файла со стороны клиента.
                 */
                @Override
                public void onError(Throwable t) {
                    log.error("Error receiving gRPC file stream for file={}", fileName, t);
                }

                /**
                 * Завершает приём файла и отправляет клиенту подтверждение с общим объёмом данных.
                 */
                @Override
                public void onCompleted() {
                    log.info("File upload completed: file={}, totalBytes={}", fileName, totalBytes);

                    UploadStatus status = UploadStatus.newBuilder()
                            .setIsSuccess(true)
                            .setMessage("File saved on server")
                            .setBytesReceived(totalBytes)
                            .build();

                    responseObserver.onNext(status);
                    responseObserver.onCompleted();
                }
            };
        }
    }
}
