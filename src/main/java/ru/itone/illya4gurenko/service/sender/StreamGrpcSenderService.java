package ru.itone.illya4gurenko.service.sender;

import com.google.protobuf.ByteString;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.stub.StreamObserver;
import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.grpc.FileChunk;
import ru.itone.illya4gurenko.grpc.FileUploadServiceGrpc;
import ru.itone.illya4gurenko.grpc.UploadStatus;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Сервис потоковой отправки файлов по протоколу gRPC в режиме клиентского стриминга.
 * Читает файл порциями по 64 КБ, передаёт чанки на gRPC-сервер и ожидает итоговый статус загрузки.
 */
public class StreamGrpcSenderService extends Base implements FileSender {

    private static final StreamGrpcSenderService INSTANCE = new StreamGrpcSenderService();
    private static final int CHUNK_SIZE = 64 * 1024;

    /**
     * Запрещает прямое создание экземпляров синглтона gRPC-отправителя.
     */
    private StreamGrpcSenderService() {
    }

    /**
     * Возвращает единственный экземпляр сервиса потоковой отправки файлов по gRPC.
     */
    public static StreamGrpcSenderService getInstance() {
        return INSTANCE;
    }

    /**
     * Передаёт локальный файл на gRPC-сервер потоком байтовых чанков и дожидается подтверждения сервера.
     */
    @Override
    public void sendFile(Path filePath, String targetUrl) throws IOException {
        String fileName = filePath.getFileName().toString();

        String cleanTarget = targetUrl
                .replaceAll("^grpc://", "")
                .replaceAll("^https?://", "");

        info("Starting gRPC stream transfer: file={}, target={}", fileName, cleanTarget);

        if (!Files.exists(filePath)) {
            error("File not found for gRPC transfer: path={}", filePath);
            return;
        }

        ManagedChannel channel = ManagedChannelBuilder.forTarget(cleanTarget)
                .usePlaintext()
                .build();

        FileUploadServiceGrpc.FileUploadServiceStub asyncStub = FileUploadServiceGrpc.newStub(channel);
        CountDownLatch finishLatch = new CountDownLatch(1);

        StreamObserver<UploadStatus> responseObserver = new StreamObserver<>() {
            /**
             * Обрабатывает итоговый статус загрузки, полученный от gRPC-сервера.
             */
            @Override
            public void onNext(UploadStatus status) {
                if (status.getIsSuccess()) {
                    info("gRPC stream upload succeeded: file={}, message={}, bytesReceived={}",
                            fileName, status.getMessage(), status.getBytesReceived());
                } else {
                    error("gRPC stream upload failed: file={}, message={}", fileName, status.getMessage());
                }
            }

            /**
             * Фиксирует ошибку, возвращённую gRPC-сервером, и освобождает ожидание завершения потока.
             */
            @Override
            public void onError(Throwable t) {
                error("Error received from gRPC server during streaming: file={}", fileName, t);
                finishLatch.countDown();
            }

            /**
             * Завершает ожидание после закрытия потока gRPC-сервером.
             */
            @Override
            public void onCompleted() {
                info("gRPC stream closed by server: file={}", fileName);
                finishLatch.countDown();
            }
        };

        StreamObserver<FileChunk> requestStream = asyncStub.uploadFile(responseObserver);

        try (InputStream inputStream = Files.newInputStream(filePath)) {
            byte[] buffer = new byte[CHUNK_SIZE];
            int bytesRead;

            while ((bytesRead = inputStream.read(buffer)) != -1) {
                FileChunk chunk = FileChunk.newBuilder()
                        .setFileName(fileName)
                        .setContent(ByteString.copyFrom(buffer, 0, bytesRead))
                        .build();

                requestStream.onNext(chunk);
            }

            requestStream.onCompleted();

            if (!finishLatch.await(1, TimeUnit.MINUTES)) {
                warn("gRPC streaming timed out waiting for server response: file={}", fileName);
            }

        } catch (Exception e) {
            error("Error while streaming file chunks via gRPC: file={}", fileName, e);
            requestStream.onError(e);
        } finally {
            channel.shutdown();
        }
    }
}
