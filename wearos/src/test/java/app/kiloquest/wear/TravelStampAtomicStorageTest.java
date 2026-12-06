package app.kiloquest.wear;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.Test;

import static org.junit.Assert.*;

/** Exercises the production codec and compare-prefix check without calling Android file APIs. */
public final class TravelStampAtomicStorageTest {
    private static TravelStampJournal.Stamp stamp(long id, long time) {
        return new TravelStampJournal.Stamp(new UUID(0, id), time);
    }

    private static byte[] encode(List<TravelStampJournal.Stamp> stamps) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            TravelStampAtomicStorage.encode(out, stamps);
        }
        return bytes.toByteArray();
    }

    private static List<TravelStampJournal.Stamp> decode(byte[] bytes) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return TravelStampAtomicStorage.decode(in);
        }
    }

    @Test public void stableUuidAndTimestampTuple() throws IOException {
        var stamp = stamp(7, 42);
        byte[] binary = ByteBuffer.allocate(28).putInt(1).putLong(0).putLong(7)
                .putLong(42).array();
        assertArrayEquals(binary, encode(List.of(stamp)));
        assertEquals(List.of(stamp), decode(binary));
    }

    @Test public void decoderRejectsMalformedBoundsBeforeAllocationAndAnyTrailingBytes() throws IOException {
        byte[] valid = encode(List.of(stamp(7, 42)));
        byte[] zeroTime = valid.clone();
        ByteBuffer.wrap(zeroTime).putLong(20, 0);
        byte[] duplicateId = ByteBuffer.allocate(52).putInt(2).putLong(0).putLong(7)
                .putLong(42).putLong(0).putLong(7).putLong(43).array();
        for (byte[] malformed : List.of(
                ByteBuffer.allocate(4).putInt(-1).array(),
                ByteBuffer.allocate(4).putInt(Integer.MAX_VALUE).array(),
                Arrays.copyOf(valid, valid.length - 1), Arrays.copyOf(valid, valid.length + 1),
                zeroTime, duplicateId)) {
            assertThrows(IOException.class, () -> decode(malformed));
        }
    }

    @Test public void encodeRefusesInvalidOrOverflowingHistoryBeforeWriting() throws IOException {
        var maximum = new ArrayList<TravelStampJournal.Stamp>();
        for (int i = 0; i < TravelStampAtomicStorage.MAX_STAMPS; i++) maximum.add(stamp(i, 1));
        assertEquals(maximum, decode(encode(maximum)));
        maximum.add(stamp(TravelStampAtomicStorage.MAX_STAMPS, 1));
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            assertThrows(IOException.class, () -> TravelStampAtomicStorage.encode(out, maximum));
            assertThrows(IOException.class, () -> TravelStampAtomicStorage.encode(
                    out, List.of(stamp(7, 10), stamp(7, 20))));
        }
        assertEquals(0, bytes.size());
    }

    @Test public void stalePrefixCannotOverwriteNewerStamps() {
        var first = stamp(1, 10);
        var second = stamp(2, 20);
        var third = stamp(3, 30);
        assertTrue(TravelStampAtomicStorage.isAppend(List.of(first), List.of(first, second)));
        assertFalse(TravelStampAtomicStorage.isAppend(List.of(first, second), List.of(first, third)));
        assertFalse(TravelStampAtomicStorage.isAppend(
                List.of(first, second), List.of(first, stamp(2, 21), third)));
        assertFalse(TravelStampAtomicStorage.isAppend(List.of(first), List.of(first)));
    }
}
