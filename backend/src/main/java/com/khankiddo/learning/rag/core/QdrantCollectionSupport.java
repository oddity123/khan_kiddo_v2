package com.khankiddo.learning.rag.core;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Collections;
import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.ExecutionException;

/**
 * Qdrant collection 初始化公共工具（余弦距离，幂等创建，兼容并发 ALREADY_EXISTS）。
 */
@Slf4j
public final class QdrantCollectionSupport {

    private QdrantCollectionSupport() {
    }

    public static void ensureCosineCollection(
            QdrantClient client, String collectionName, int dimension, String logPrefix)
            throws ExecutionException, InterruptedException {
        Boolean exists = client.collectionExistsAsync(collectionName).get();
        if (Boolean.TRUE.equals(exists)) {
            log.info("{}: Qdrant collection 已存在 name={}", logPrefix, collectionName);
            return;
        }
        Collections.VectorParams vectorParams = Collections.VectorParams.newBuilder()
                .setSize(dimension)
                .setDistance(Collections.Distance.Cosine)
                .build();
        try {
            client.createCollectionAsync(collectionName, vectorParams).get();
            log.info(
                    "{}: 已创建 Qdrant collection name={} dimension={} distance=Cosine",
                    logPrefix,
                    collectionName,
                    dimension);
        } catch (ExecutionException ex) {
            if (isAlreadyExists(ex)) {
                log.info("{}: Qdrant collection 已存在（并发创建）name={}", logPrefix, collectionName);
                return;
            }
            throw ex;
        }
    }

    private static boolean isAlreadyExists(ExecutionException ex) {
        Throwable cause = ex.getCause();
        if (!(cause instanceof StatusRuntimeException statusEx)) {
            return false;
        }
        return Status.Code.ALREADY_EXISTS.equals(statusEx.getStatus().getCode());
    }
}
