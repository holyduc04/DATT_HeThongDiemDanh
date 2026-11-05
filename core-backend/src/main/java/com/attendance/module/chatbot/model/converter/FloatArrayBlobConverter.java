package com.attendance.module.chatbot.model.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Converts float[] embedding vectors into compact IEEE 754 float32 byte arrays (MEDIUMBLOB).
 * Zero-overhead memory conversion via ByteBuffer.
 */
@Converter
public class FloatArrayBlobConverter implements AttributeConverter<float[], byte[]> {

    @Override
    public byte[] convertToDatabaseColumn(float[] attribute) {
        if (attribute == null || attribute.length == 0) {
            return new byte[0];
        }
        ByteBuffer byteBuffer = ByteBuffer.allocate(attribute.length * 4);
        byteBuffer.order(ByteOrder.LITTLE_ENDIAN);
        for (float v : attribute) {
            byteBuffer.putFloat(v);
        }
        return byteBuffer.array();
    }

    @Override
    public float[] convertToEntityAttribute(byte[] dbData) {
        if (dbData == null || dbData.length == 0) {
            return new float[0];
        }
        ByteBuffer byteBuffer = ByteBuffer.wrap(dbData);
        byteBuffer.order(ByteOrder.LITTLE_ENDIAN);
        FloatBuffer floatBuffer = byteBuffer.asFloatBuffer();
        float[] floats = new float[floatBuffer.remaining()];
        floatBuffer.get(floats);
        return floats;
    }
}
