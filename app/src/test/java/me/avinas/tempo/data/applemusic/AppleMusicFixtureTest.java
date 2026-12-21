package me.avinas.tempo.data.applemusic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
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

    private static String instant(Long value) {
        return value == null ? "" : Instant.ofEpochMilli(value).toString();
    }
}
