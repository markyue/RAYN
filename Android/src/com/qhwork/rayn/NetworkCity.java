package com.qhwork.rayn;

import java.io.IOException;
import java.io.InputStream;
import java.net.CookieHandler;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Resolve the connection's public egress to a city hint. Never send a page value or return an address. */
final class NetworkCity {
    private static final String ENDPOINT = "https://ip9.com.cn/get";
    private static final int LIMIT = 4096;
    private static final long MAX_NANOS = 5_800_000_000L;
    private static final Pattern LABEL = Pattern.compile("[\u3400-\u4dbf\u4e00-\u9fff]{2,32}");

    private NetworkCity() {}

    static byte[] read() throws IOException {
        return read((HttpsURLConnection) new URL(ENDPOINT).openConnection());
    }

    static byte[] read(HttpsURLConnection connection) throws IOException {
        long start = System.nanoTime();
        try {
            if (!ENDPOINT.equals(connection.getURL().toString()) || CookieHandler.getDefault() != null) {
                throw new IOException("Unexpected connection");
            }
            connection.setRequestMethod("GET");
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setAllowUserInteraction(false);
            connection.setConnectTimeout(3200);
            connection.setReadTimeout(3800);
            connection.setRequestProperty("User-Agent", "RAYN/1.0.7");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("Cache-Control", "no-store");
            if (connection.getResponseCode() != 200) throw new IOException("City unavailable");
            String type = connection.getContentType();
            String encoding = connection.getContentEncoding();
            long length = connection.getContentLengthLong();
            if (type == null || !"application/json".equalsIgnoreCase(type.split(";", 2)[0].trim())
                    || (encoding != null && !"identity".equalsIgnoreCase(encoding))
                    || length == 0 || length > LIMIT) throw new IOException("Unexpected city response");
            try (InputStream input = connection.getInputStream()) {
                byte[] bytes = new byte[LIMIT + 1];
                int size = 0;
                while (size <= LIMIT) {
                    if (System.nanoTime() - start >= MAX_NANOS) throw new SocketTimeoutException();
                    int count = input.read(bytes, size, bytes.length - size);
                    if (count == -1) break;
                    size += count;
                }
                if (System.nanoTime() - start >= MAX_NANOS) throw new SocketTimeoutException();
                if (size == 0 || size > LIMIT || (length >= 0 && size != length)) {
                    throw new IOException("Invalid city response length");
                }
                String body = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, size)).toString();
                return sanitize(body);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static boolean mainlandLabel(String value) {
        return LABEL.matcher(value).matches() && !value.startsWith("香港") && !value.startsWith("澳门")
            && !value.startsWith("澳門") && !value.startsWith("台湾") && !value.startsWith("臺灣");
    }

    private static byte[] sanitize(String body) throws IOException {
        // The service returns a flat data object. Bound nesting before the recursive JSON reader.
        int containers = 0;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if ((c == '{' || c == '[') && ++containers > 8) throw new IOException("Unexpected city response");
        }
        try {
            JSONTokener reader = new JSONTokener(body);
            Object value = reader.nextValue();
            if (!(value instanceof JSONObject) || reader.nextClean() != 0) throw new IOException("Invalid response");
            JSONObject root = (JSONObject) value;
            JSONObject data = root.getJSONObject("data");
            Object type = data.opt("ip_type");
            if (!Integer.valueOf(200).equals(root.opt("ret")) || !"中国".equals(data.opt("country"))
                    || !"cn".equals(data.opt("country_code"))
                    || (type != null && !"ISP".equals(type) && !"BUS".equals(type))
                    || !(data.opt("prov") instanceof String) || !(data.opt("city") instanceof String)) {
                throw new IOException("City unavailable");
            }
            String province = data.getString("prov").trim();
            String city = data.getString("city").trim();
            if (!mainlandLabel(province) || !mainlandLabel(city)) throw new IOException("Invalid city labels");
            return new JSONObject().put("country_code", "cn").put("prov", province).put("city", city)
                .toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException invalid) {
            // Parser diagnostics can include the raw response. Never propagate or log them.
            throw new IOException("Invalid city response");
        }
    }
}
