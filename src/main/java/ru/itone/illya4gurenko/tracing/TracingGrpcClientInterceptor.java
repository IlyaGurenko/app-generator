package ru.itone.illya4gurenko.tracing;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ForwardingClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;

import java.util.Map;

/**
 * gRPC client interceptor: кладёт traceparent/tracestate из текущего
 * OpenTelemetry-контекста в gRPC Metadata исходящего вызова.
 */
public final class TracingGrpcClientInterceptor implements ClientInterceptor {

    @Override
    public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(
            MethodDescriptor<ReqT, RespT> method, CallOptions callOptions, Channel next) {

        return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, callOptions)) {
            @Override
            public void start(Listener<RespT> responseListener, Metadata headers) {
                Map<String, String> carrier = TracingRegistry.getInstance().currentTraceHeaders();
                carrier.forEach((key, value) ->
                        headers.put(Metadata.Key.of(key, Metadata.ASCII_STRING_MARSHALLER), value));
                super.start(responseListener, headers);
            }
        };
    }
}
