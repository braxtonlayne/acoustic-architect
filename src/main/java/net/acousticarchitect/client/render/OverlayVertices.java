package net.acousticarchitect.client.render;

import java.util.Arrays;

/**
 * Growable list of float vertices stored as packed x, y, z triples. Capacity only grows, so a reused instance stops
 * allocating once it has reached its working size. Not thread-safe.
 */
public final class OverlayVertices {
    private float[] data = new float[96];
    private int size;

    public void clear() {
        size = 0;
    }

    public int vertexCount() {
        return size / 3;
    }

    public float x(int index) {
        return data[index * 3];
    }

    public float y(int index) {
        return data[index * 3 + 1];
    }

    public float z(int index) {
        return data[index * 3 + 2];
    }

    public void add(float x, float y, float z) {
        if (size + 3 > data.length) {
            data = Arrays.copyOf(data, data.length * 2);
        }
        data[size] = x;
        data[size + 1] = y;
        data[size + 2] = z;
        size += 3;
    }
}
