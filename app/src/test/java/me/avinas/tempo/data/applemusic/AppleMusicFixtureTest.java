package me.avinas.tempo.data.applemusic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.Test;

public class AppleMusicFixtureTest {
    private static BufferedReader fixture(String name) {
        String resource = "/import-lab/apple-music/" + name;
        InputStream stream = Objects.requireNonNull(
            AppleMusicFixtureTest.class.getResourceAsStream(resource), resource);
        return new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    @Test
    public void activityRowsMatchReviewedGoldens() throws IOException {
        for (String name : List.of("legacy-activity", "recent-activity")) {
            List<String> actual = new ArrayList<>();
            try (AppleMusicCsv csv = new AppleMusicCsv(fixture(name + ".csv"));
                 BufferedReader golden = fixture(name + ".tsv")) {
                assertTrue(name, csv.isPlayActivity());
                actual.add("title\tartist\talbum\tstartUtc\tendUtc\tplayedMs\ttrackMs\toffsetMinutes\tplayback");
                AppleMusicCsv.Row row;
                while ((row = csv.next()) != null) {
                    Long listened = row.playedMs();
                    actual.add(String.join("\t", row.title(), row.artist(), row.album(),
                        instant(listened == null ? null : row.startMs(listened)), instant(row.endMs()),
                        Objects.toString(listened, ""), Objects.toString(row.trackMs(), ""),
                        Objects.toString(row.offsetMinutes(), ""), Boolean.toString(row.isPlayback())));
                }
                assertEquals(name, golden.lines().toList(), actual);
            }
        }
    }

    @Test
    public void dailyTrackSummaryDoesNotQualifyAsPlayActivity() throws IOException {
        try (AppleMusicCsv csv = new AppleMusicCsv(fixture("daily-tracks.csv"))) {
            assertFalse(csv.isPlayActivity());
            AppleMusicCsv.Row row = csv.next();
            assertEquals("Lake Relay", row.artist());
            assertEquals("First Light - Live", row.title());
            assertNull(csv.next());
        }
    }

    @Test
    public void markedUtf16KeepsMultilingualMetadata() throws IOException {
        String header = "Content Name,Artist Name,Event Start Timestamp,Play Duration Milliseconds";
        String content = header + "\r\n白い月,Björk,2024-03-01T00:00:00Z,71100";
        for (boolean littleEndian : List.of(true, false)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            bytes.write(littleEndian ? 0xff : 0xfe);
            bytes.write(littleEndian ? 0xfe : 0xff);
            bytes.write(content.getBytes(littleEndian
                ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16BE));
            try (AppleMusicCsv csv = new AppleMusicCsv(AppleMusicCsvEncoding.open(
                    new ByteArrayInputStream(bytes.toByteArray())))) {
                assertTrue(csv.isPlayActivity());
                AppleMusicCsv.Row row = csv.next();
                assertEquals("白い月", row.title());
                assertEquals("Björk", row.artist());
                assertEquals(Long.valueOf(71100L), row.playedMs());
                assertNull(csv.next());
            }
        }
    }

    @Test
    public void reportedStartIsDistinctFromEndDerivedStart() throws IOException {
        String input = "Content Name,Artist Name,Event Start Timestamp,Event End Timestamp,"
            + "Play Duration Milliseconds\n"
            + "Explicit,Artist,2024-03-01T00:00:01Z,2024-03-01T00:01:00Z,46000\n"
            + "Derived,Artist,,2024-03-01T00:01:00Z,46000\n";
        try (AppleMusicCsv csv = new AppleMusicCsv(new StringReader(input))) {
            AppleMusicCsv.Row explicit = csv.next();
            AppleMusicCsv.Row derived = csv.next();
            assertEquals("2024-03-01T00:00:01Z", instant(explicit.reportedStartMs()));
            assertEquals(explicit.reportedStartMs(), explicit.startMs(explicit.playedMs()));
            assertNull(derived.reportedStartMs());
            assertEquals("2024-03-01T00:00:14Z", instant(derived.startMs(derived.playedMs())));
        }
    }

    @Test(expected = IOException.class)
    public void malformedUtf8DoesNotSilentlyChangeTrackMetadata() throws IOException {
        byte[] malformed = {(byte) 0xc3, 0x28};
        try (BufferedReader reader = AppleMusicCsvEncoding.open(new ByteArrayInputStream(malformed))) {
            reader.readLine();
        }
    }

    private static String instant(Long value) {
        return value == null ? "" : Instant.ofEpochMilli(value).toString();
    }
}
