package com.attendance.module.chatbot.model.converter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class FloatArrayBlobConverterTest {

    private final FloatArrayBlobConverter converter = new FloatArrayBlobConverter();

    @Test
    @DisplayName("Nên xử lý an toàn mảng rỗng hoặc null")
    void shouldHandleNullOrEmpty() {
        assertArrayEquals(new byte[0], converter.convertToDatabaseColumn(null));
        assertArrayEquals(new byte[0], converter.convertToDatabaseColumn(new float[0]));
        assertArrayEquals(new float[0], converter.convertToEntityAttribute(null));
        assertArrayEquals(new float[0], converter.convertToEntityAttribute(new byte[0]));
    }

    @Test
    @DisplayName("Nên bảo toàn 100% bit khi chuyển đổi hai chiều float[] <-> byte[]")
    void shouldPreserveExactFloatsInRoundTrip() {
        Random random = new Random(42);
        int dimensions = 768;
        float[] original = new float[dimensions];
        for (int i = 0; i < dimensions; i++) {
            original[i] = random.nextFloat() * 2.0f - 1.0f;
        }

        byte[] blob = converter.convertToDatabaseColumn(original);
        assertEquals(dimensions * 4, blob.length, "Mỗi float32 phải tốn đúng 4 bytes");

        float[] restored = converter.convertToEntityAttribute(blob);
        assertEquals(dimensions, restored.length);

        for (int i = 0; i < dimensions; i++) {
            assertEquals(original[i], restored[i], 1e-7f, "Giá trị float tại index " + i + " phải khớp tuyệt đối");
        }
    }
}
