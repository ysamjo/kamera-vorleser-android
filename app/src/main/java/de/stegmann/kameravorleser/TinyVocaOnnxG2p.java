package de.stegmann.kameravorleser;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TinyVocaOnnxG2p implements TinyVocaPhonemizer.UnknownWordG2p, Closeable {
    private final OrtEnvironment environment;
    private final OrtSession session;
    private final Map<Integer, Integer> letterIds = new HashMap<>();
    private final List<String> symbols;

    public TinyVocaOnnxG2p(OrtEnvironment env, File g2pOnnxFile, File g2pJsonFile)
            throws OrtException, IOException {
        environment = env;
        String json = readFile(g2pJsonFile);
        String lettersText = extractStringField(json, "letters");
        symbols = Collections.unmodifiableList(extractStringArray(json, "symbols"));
        int index = 0;
        for (int i = 0; i < lettersText.length(); ) {
            int codePoint = lettersText.codePointAt(i);
            i += Character.charCount(codePoint);
            letterIds.put(codePoint, index + 1);
            index++;
        }
        session = env.createSession(g2pOnnxFile.getAbsolutePath());
    }

    private String spellable(String word) {
        String normalized = Normalizer.normalize(word.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < normalized.length(); ) {
            int codePoint = normalized.codePointAt(i);
            i += Character.charCount(codePoint);
            if (letterIds.containsKey(codePoint)) {
                out.appendCodePoint(codePoint);
            } else {
                String decomposed = Normalizer.normalize(
                        new String(Character.toChars(codePoint)), Normalizer.Form.NFKD);
                for (int j = 0; j < decomposed.length(); ) {
                    int decomposedCodePoint = decomposed.codePointAt(j);
                    j += Character.charCount(decomposedCodePoint);
                    if (letterIds.containsKey(decomposedCodePoint)) {
                        out.appendCodePoint(decomposedCodePoint);
                    }
                }
            }
        }
        String result = out.toString();
        int start = 0;
        int end = result.length();
        while (start < end && result.charAt(start) == '\'') {
            start++;
        }
        while (end > start && result.charAt(end - 1) == '\'') {
            end--;
        }
        return result.substring(start, end);
    }

    @Override
    public synchronized List<TinyVocaSymbols.Phone> predict(String word) {
        String spelled = spellable(word);
        if (spelled.isEmpty()) {
            return new ArrayList<>();
        }
        long[] inputIds = new long[spelled.codePointCount(0, spelled.length())];
        int position = 0;
        for (int i = 0; i < spelled.length(); ) {
            int codePoint = spelled.codePointAt(i);
            i += Character.charCount(codePoint);
            Integer id = letterIds.get(codePoint);
            if (id == null) {
                return new ArrayList<>();
            }
            inputIds[position++] = id;
        }
        List<TinyVocaSymbols.Phone> out = new ArrayList<>();
        try (OnnxTensor input = OnnxTensor.createTensor(
                environment, LongBuffer.wrap(inputIds), new long[]{1, inputIds.length})) {
            Map<String, OnnxTensor> feeds = Collections.singletonMap("letter_ids", input);
            try (OrtSession.Result result = session.run(feeds)) {
                OnnxValue value = result.get(0);
                if (!(value instanceof OnnxTensor)) {
                    throw new IllegalStateException("unexpected ONNX G2P output");
                }
                LongBuffer labels = ((OnnxTensor) value).getLongBuffer();
                if (labels == null) {
                    throw new IllegalStateException("unexpected ONNX G2P output type");
                }
                long previous = 0;
                for (int i = 0; i < labels.capacity(); i++) {
                    long label = labels.get(i);
                    if (label != previous && label != 0) {
                        long symbolIndex = label - 1;
                        if (symbolIndex >= 0 && symbolIndex < symbols.size()) {
                            String token = symbols.get((int) symbolIndex);
                            int stress = 0;
                            String phone = token;
                            if (token.startsWith("ˈ")) {
                                stress = 1;
                                phone = token.substring(1);
                            } else if (token.startsWith("ˌ")) {
                                stress = 2;
                                phone = token.substring(1);
                            }
                            if (TinyVocaSymbols.PHONE_SET.contains(phone)) {
                                int effectiveStress = TinyVocaSymbols.VOWEL_SET.contains(phone) ? stress : 0;
                                out.add(new TinyVocaSymbols.Phone(phone, effectiveStress));
                            }
                        }
                    }
                    previous = label;
                }
            }
        } catch (OrtException error) {
            throw new IllegalStateException("ONNX G2P prediction failed", error);
        }
        return out;
    }

    @Override
    public synchronized void close() throws IOException {
        try {
            session.close();
        } catch (OrtException error) {
            throw new IOException("cannot close ONNX G2P session", error);
        }
    }

    private static String readFile(File file) throws IOException {
        try (FileInputStream input = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String extractStringField(String json, String field) throws IOException {
        int valueStart = findValueStart(json, field);
        if (valueStart < 0 || json.charAt(valueStart) != '"') {
            throw new IOException("missing string field " + field);
        }
        int[] next = new int[1];
        return parseJsonString(json, valueStart, next);
    }

    private static List<String> extractStringArray(String json, String field) throws IOException {
        int position = findValueStart(json, field);
        if (position < 0 || json.charAt(position) != '[') {
            throw new IOException("missing array field " + field);
        }
        List<String> out = new ArrayList<>();
        position++;
        int length = json.length();
        while (position < length) {
            position = skipWhitespace(json, position);
            if (position >= length) {
                break;
            }
            char ch = json.charAt(position);
            if (ch == ']') {
                return out;
            }
            if (ch != '"') {
                throw new IOException("expected string in array " + field);
            }
            int[] next = new int[1];
            out.add(parseJsonString(json, position, next));
            position = skipWhitespace(json, next[0]);
            if (position < length && json.charAt(position) == ',') {
                position++;
            } else if (position < length && json.charAt(position) == ']') {
                return out;
            } else {
                throw new IOException("malformed array field " + field);
            }
        }
        throw new IOException("unterminated array field " + field);
    }

    private static int findValueStart(String json, String field) {
        String needle = "\"" + field + "\"";
        int index = json.indexOf(needle);
        if (index < 0) {
            return -1;
        }
        int position = index + needle.length();
        position = skipWhitespace(json, position);
        if (position >= json.length() || json.charAt(position) != ':') {
            return -1;
        }
        position++;
        return skipWhitespace(json, position);
    }

    private static int skipWhitespace(String text, int position) {
        while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
            position++;
        }
        return position;
    }

    private static String parseJsonString(String json, int start, int[] nextPosition) throws IOException {
        StringBuilder out = new StringBuilder();
        int position = start + 1;
        while (position < json.length()) {
            char ch = json.charAt(position++);
            if (ch == '"') {
                nextPosition[0] = position;
                return out.toString();
            }
            if (ch != '\\') {
                out.append(ch);
                continue;
            }
            if (position >= json.length()) {
                break;
            }
            char escape = json.charAt(position++);
            switch (escape) {
                case '"':
                case '\\':
                case '/':
                    out.append(escape);
                    break;
                case 'b':
                    out.append('\b');
                    break;
                case 'f':
                    out.append('\f');
                    break;
                case 'n':
                    out.append('\n');
                    break;
                case 'r':
                    out.append('\r');
                    break;
                case 't':
                    out.append('\t');
                    break;
                case 'u':
                    if (position + 4 > json.length()) {
                        throw new IOException("invalid unicode escape");
                    }
                    int code = Integer.parseInt(json.substring(position, position + 4), 16);
                    out.append((char) code);
                    position += 4;
                    break;
                default:
                    throw new IOException("invalid escape in JSON string");
            }
        }
        throw new IOException("unterminated JSON string");
    }
}
