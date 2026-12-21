package me.avinas.tempo.data.applemusic;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Reads explicitly marked Apple CSV encodings without buffering the export. */
final class AppleMusicCsvEncoding {
    private AppleMusicCsvEncoding() {}

    static BufferedReader open(InputStream stream) throws IOException {
        PushbackInputStream input = new PushbackInputStream(stream, 3);
        try {
            byte[] prefix = new byte[3];
            int length = 0;
            while (length < prefix.length) {
                int next = input.read();
                if (next < 0) break;
                prefix[length++] = (byte) next;
            }
            Charset charset = StandardCharsets.UTF_8;
            int bomLength = 0;
            if (length >= 2 && prefix[0] == (byte) 0xff && prefix[1] == (byte) 0xfe) {
                charset = StandardCharsets.UTF_16LE;
                bomLength = 2;
            } else if (length >= 2 && prefix[0] == (byte) 0xfe && prefix[1] == (byte) 0xff) {
                charset = StandardCharsets.UTF_16BE;
                bomLength = 2;
            } else if (length == 3 && prefix[0] == (byte) 0xef
                    && prefix[1] == (byte) 0xbb && prefix[2] == (byte) 0xbf) {
                bomLength = 3;
            }
            input.unread(prefix, bomLength, length - bomLength);
            return new BufferedReader(new InputStreamReader(input, charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)));
        } catch (IOException failure) {
            try {
                input.close();
            } catch (IOException closing) {
                failure.addSuppressed(closing);
            }
            throw failure;
        }
    }
}
