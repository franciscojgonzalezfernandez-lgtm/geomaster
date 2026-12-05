package com.geomaster.core.providers;

import com.openai.models.embeddings.CreateEmbeddingResponse;
import com.openai.models.embeddings.Embedding;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Request shape and response mapping of the OpenAI embeddings call, without network (artifacts REQ-4). */
class OpenAiEmbeddingProviderTest {

    private static Embedding embedding(long index, Float... values) {
        return Embedding.builder().index(index).embedding(List.of(values)).build();
    }

    private static CreateEmbeddingResponse response(Embedding... data) {
        return CreateEmbeddingResponse.builder().model("text-embedding-3-small").data(List.of(data))
                .usage(CreateEmbeddingResponse.Usage.builder().promptTokens(12).totalTokens(12).build()).build();
    }

    @Test
    void vectorsFollowTheInputOrderNotTheResponseOrder() {
        List<float[]> v = OpenAiEmbeddingProvider.toVectors(response(embedding(1, 3f, 4f), embedding(0, 1f, 2f)), 2, 2);
        assertArrayEquals(new float[] {1f, 2f}, v.get(0));
        assertArrayEquals(new float[] {3f, 4f}, v.get(1));
    }

    @Test
    void aMissingVectorOrAWrongWidthFailsWithoutRetry() {
        ProviderException count = assertThrows(ProviderException.class,
                () -> OpenAiEmbeddingProvider.toVectors(response(embedding(0, 1f, 2f)), 2, 2));
        assertFalse(count.retryable());
        assertThrows(ProviderException.class,
                () -> OpenAiEmbeddingProvider.toVectors(response(embedding(0, 1f, 2f, 3f)), 1, 2));
    }

    @Test
    void requestCarriesModelDimensionsAndNoBlankInput() {
        var params = new OpenAiEmbeddingProvider(null, "text-embedding-3-large", 1536).params(List.of("Kurse", "  "));
        assertEquals("text-embedding-3-large", params.model().asString());
        assertEquals(1536L, params.dimensions().orElseThrow());
        assertEquals(List.of("Kurse", " "), params.input().asArrayOfStrings());
    }
}
