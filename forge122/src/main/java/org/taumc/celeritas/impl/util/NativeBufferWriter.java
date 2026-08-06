package org.taumc.celeritas.impl.util;

import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

public final class NativeBufferWriter {
    private static final Support SUPPORT = resolveSupport();

    private NativeBufferWriter() {
    }

    public static boolean isSupported() {
        return SUPPORT != null;
    }

    public static boolean tryPutInt(IntBuffer buffer, int index, int value) {
        if (SUPPORT == null || buffer == null || !buffer.isDirect() || buffer.isReadOnly()
                || buffer.order() != ByteOrder.nativeOrder() || index < 0 || index >= buffer.limit()) {
            return false;
        }

        long address = SUPPORT.unsafe.getLong(buffer, SUPPORT.addressOffset);
        if (address == 0L || (address & 3L) != 0L) {
            return false;
        }

        SUPPORT.unsafe.putInt(address + (long) index * Integer.BYTES, value);
        return true;
    }

    private static Support resolveSupport() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Unsafe unsafe = (Unsafe) field.get(null);
            long addressOffset = unsafe.objectFieldOffset(Buffer.class.getDeclaredField("address"));
            IntBuffer buffer = ByteBuffer.allocateDirect(Integer.BYTES).order(ByteOrder.nativeOrder()).asIntBuffer();
            long address = unsafe.getLong(buffer, addressOffset);
            if (address == 0L || (address & 3L) != 0L) {
                return null;
            }

            int expected = 0x13579BDF;
            unsafe.putInt(address, expected);
            if (buffer.get(0) != expected) {
                return null;
            }

            return new Support(unsafe, addressOffset);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return null;
        }
    }

    private static final class Support {
        private final Unsafe unsafe;
        private final long addressOffset;

        private Support(Unsafe unsafe, long addressOffset) {
            this.unsafe = unsafe;
            this.addressOffset = addressOffset;
        }
    }
}
