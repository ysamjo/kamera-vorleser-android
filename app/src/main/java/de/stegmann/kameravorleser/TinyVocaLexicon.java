package de.stegmann.kameravorleser;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

public final class TinyVocaLexicon implements Closeable {
    private static final int CACHE_MAX_ENTRIES = 32;

    private final RandomAccessFile file;
    private final String[] firstKeys;
    private final long[] blockOffsets;
    private final int[] compressedLengths;
    private final long blocksStart;
    private final LinkedHashMap<Integer, Map<String, String>> cache;
    private boolean closed;

    public TinyVocaLexicon(File dlexFile) throws IOException {
        RandomAccessFile opened = new RandomAccessFile(dlexFile, "r");
        try {
            byte[] magic = new byte[4];
            opened.readFully(magic);
            if (magic[0] != 'D' || magic[1] != 'L' || magic[2] != 'E' || magic[3] != 'X') {
                throw new IOException("invalid lexicon magic");
            }
            int version = opened.readUnsignedShort();
            if (version != 1) {
                throw new IOException("unsupported lexicon version " + version);
            }
            long countLong = readU32(opened);
            if (countLong > Integer.MAX_VALUE) {
                throw new IOException("lexicon block count too large");
            }
            int count = (int) countLong;
            firstKeys = new String[count];
            blockOffsets = new long[count];
            compressedLengths = new int[count];
            for (int i = 0; i < count; i++) {
                int keyLength = opened.readUnsignedShort();
                byte[] keyBytes = new byte[keyLength];
                opened.readFully(keyBytes);
                firstKeys[i] = new String(keyBytes, StandardCharsets.UTF_8);
                long offset = readU32(opened);
                long length = readU32(opened);
                if (length > Integer.MAX_VALUE) {
                    throw new IOException("lexicon block too large");
                }
                blockOffsets[i] = offset;
                compressedLengths[i] = (int) length;
            }
            blocksStart = opened.getFilePointer();
        } catch (IOException | RuntimeException error) {
            try {
                opened.close();
            } catch (IOException ignored) {
                // Preserve the original failure.
            }
            throw error;
        }
        file = opened;
        cache = new LinkedHashMap<Integer, Map<String, String>>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Integer, Map<String, String>> eldest) {
                return size() > CACHE_MAX_ENTRIES;
            }
        };
    }

    public synchronized String lookup(String lowerWord) {
        if (lowerWord == null || firstKeys.length == 0) {
            return null;
        }
        if (closed) {
            throw new IllegalStateException("lexicon is closed");
        }
        int low = 0;
        int high = firstKeys.length - 1;
        int best = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            int comparison = firstKeys[mid].compareTo(lowerWord);
            if (comparison <= 0) {
                best = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        if (best < 0) {
            return null;
        }
        Map<String, String> block;
        try {
            block = loadBlock(best);
        } catch (IOException error) {
            throw new IllegalStateException("cannot read lexicon block", error);
        }
        return block.get(lowerWord);
    }

    private Map<String, String> loadBlock(int index) throws IOException {
        Map<String, String> cached = cache.get(index);
        if (cached != null) {
            return cached;
        }
        long blockLength = file.length();
        long start = blocksStart + blockOffsets[index];
        int compressedLength = compressedLengths[index];
        if (start < 0 || start + compressedLength > blockLength) {
            throw new IOException("lexicon block out of range");
        }
        file.seek(start);
        byte[] compressed = new byte[compressedLength];
        file.readFully(compressed);
        String decompressed = inflate(compressed);
        Map<String, String> block = new HashMap<>();
        String previousWord = "";
        for (String line : decompressed.split("\n", -1)) {
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            if (line.isEmpty()) {
                continue;
            }
            int firstTab = line.indexOf('\t');
            if (firstTab < 0) {
                throw new IOException("malformed lexicon line: " + line);
            }
            int secondTab = line.indexOf('\t', firstTab + 1);
            if (secondTab < 0) {
                throw new IOException("malformed lexicon line: " + line);
            }
            int lcp = Integer.parseInt(line.substring(0, firstTab));
            String suffix = line.substring(firstTab + 1, secondTab);
            String phones = line.substring(secondTab + 1);
            int codePoints = previousWord.codePointCount(0, previousWord.length());
            if (lcp < 0 || lcp > codePoints) {
                throw new IOException("invalid lexicon prefix length " + lcp);
            }
            int prefixEnd = previousWord.offsetByCodePoints(0, lcp);
            String word = previousWord.substring(0, prefixEnd) + suffix;
            block.put(word, phones);
            previousWord = word;
        }
        cache.put(index, block);
        return block;
    }

    private static String inflate(byte[] compressed) throws IOException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(256, compressed.length * 4));
            byte[] buffer = new byte[8192];
            while (!inflater.finished()) {
                int produced;
                try {
                    produced = inflater.inflate(buffer);
                } catch (DataFormatException error) {
                    throw new IOException("invalid zlib stream in lexicon", error);
                }
                if (produced > 0) {
                    out.write(buffer, 0, produced);
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    throw new IOException("truncated zlib stream in lexicon");
                } else {
                    throw new IOException("stalled zlib stream in lexicon");
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            inflater.end();
        }
    }

    private static long readU32(RandomAccessFile input) throws IOException {
        long b0 = input.readUnsignedByte();
        long b1 = input.readUnsignedByte();
        long b2 = input.readUnsignedByte();
        long b3 = input.readUnsignedByte();
        return (b0 << 24) | (b1 << 16) | (b2 << 8) | b3;
    }

    @Override
    public synchronized void close() throws IOException {
        if (!closed) {
            closed = true;
            cache.clear();
            file.close();
        }
    }
}
