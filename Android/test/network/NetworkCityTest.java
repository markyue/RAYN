package com.qhwork.rayn;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.Collections;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Offline JVM tests. Use an org.json jar only for this host test, not the Android package. */
public final class NetworkCityTest {
    private static final String URL_TEXT = "https://ip9.com.cn/get";
    private static final String SAMPLE = "{\"ret\":200,\"data\":{\"country\":\"中国\",\"country_code\":\"cn\","
        + "\"prov\":\"江苏\",\"city\":\"南京\",\"ip\":\"example\",\"isp\":\"example\"}}";
    private static int checks;

    private NetworkCityTest() {}

    private static final class Reply extends HttpsURLConnection {
        int status = 200;
        String type = "application/json; charset=utf-8", encoding;
        byte[] body = SAMPLE.getBytes(StandardCharsets.UTF_8);
        long length = -1;
        boolean requested, disconnected;
        Reply(String suffix) throws IOException { super(new URL(URL_TEXT + suffix)); }
        @Override public int getResponseCode() { requested = true; return status; }
        @Override public String getContentType() { return type; }
        @Override public String getContentEncoding() { return encoding; }
        @Override public long getContentLengthLong() { return length; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(body); }
        @Override public void disconnect() { disconnected = true; }
        @Override public void connect() { throw new AssertionError("No real sockets"); }
        @Override public boolean usingProxy() { return false; }
        @Override public String getCipherSuite() { throw new AssertionError(); }
        @Override public Certificate[] getLocalCertificates() { throw new AssertionError(); }
        @Override public Certificate[] getServerCertificates() { throw new AssertionError(); }
    }

    private static void expect(boolean result) {
        checks++;
        if (!result) throw new AssertionError("Network city check " + checks);
    }

    private static void rejected(Reply reply) {
        try {
            NetworkCity.read(reply);
            throw new AssertionError("Unexpected city accepted");
        } catch (IOException expected) {
            expect(reply.disconnected && !expected.getMessage().contains("example") && expected.getCause() == null);
        }
    }

    private static void accepted(Reply reply) throws Exception {
        JSONObject result = new JSONObject(new String(NetworkCity.read(reply), StandardCharsets.UTF_8));
        expect(result.length() == 3 && "cn".equals(result.getString("country_code"))
            && "江苏".equals(result.getString("prov")) && "南京".equals(result.getString("city")));
        expect(reply.requested && reply.disconnected);
    }

    public static void main(String[] args) throws Exception {
        String local = WeatherPolicy.ORIGIN + "/network-city.json";
        String csp = WeatherPolicy.contentPolicy("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        expect(csp.contains("connect-src " + local + " ") && !csp.contains("ip9.com.cn"));
        expect(!WeatherPolicy.provider(local) && !WeatherPolicy.localPage(local) && !WeatherPolicy.externalCredit(local));
        expect(!WeatherPolicy.provider(URL_TEXT) && !WeatherPolicy.externalCredit(URL_TEXT));
        expect(WeatherPolicy.localCityRequest(local, Collections.emptyMap()));
        expect(WeatherPolicy.localCityRequest(local, Collections.singletonMap("origin", WeatherPolicy.ORIGIN)));
        expect(WeatherPolicy.localCityRequest(local, Collections.singletonMap("Referer", WeatherPolicy.HOME + "#home")));
        expect(WeatherPolicy.localCityRequest(local, Collections.singletonMap("Sec-Fetch-Site", "same-origin")));
        for (String header : new String[]{"Origin", "refereR", "sec-fetch-site"}) {
            expect(!WeatherPolicy.localCityRequest(local, Collections.singletonMap(header, "https://other.example")));
        }
        expect(!WeatherPolicy.client(false, false).contains("RAYN-TV"));
        expect(!WeatherPolicy.client(false, true).contains("RAYN-IP-ONLY"));
        expect(WeatherPolicy.client(true, true).endsWith(" RAYN-TV"));
        expect(WeatherPolicy.client(true, false).endsWith(" RAYN-TV RAYN-IP-ONLY"));

        Reply reply = new Reply("");
        accepted(reply);
        expect("GET".equals(reply.getRequestMethod()) && !reply.getDoOutput());
        expect(!reply.getInstanceFollowRedirects() && !reply.getAllowUserInteraction() && !reply.getUseCaches());
        expect("no-store".equals(reply.getRequestProperty("Cache-Control")));
        expect(reply.getConnectTimeout() == 3200 && reply.getReadTimeout() == 3800);
        for (String header : new String[]{"Origin", "Referer", "Cookie", "Authorization", "X-Forwarded-For"}) {
            expect(reply.getRequestProperty(header) == null);
        }
        for (String suffix : new String[]{"?query", "#hash", "/", ".js"}) {
            expect(!WeatherPolicy.localCityRequest(local + suffix, Collections.emptyMap()));
            Reply altered = new Reply(suffix);
            rejected(altered);
            expect(!altered.requested);
        }
        for (int status : new int[]{204, 206, 301, 302, 307, 308, 403, 429, 500}) {
            Reply bad = new Reply("");
            bad.status = status;
            rejected(bad);
        }
        for (String type : new String[]{"ISP", "BUS"}) {
            Reply valid = new Reply("");
            valid.body = SAMPLE.replace("\"ip\":\"example\"", "\"ip_type\":\"" + type + "\"")
                .getBytes(StandardCharsets.UTF_8);
            valid.length = valid.body.length;
            accepted(valid);
        }
        for (String raw : new String[]{"", "{}", "[]", "[[[[[[[[[[", "not json", SAMPLE + " trailing",
                SAMPLE.replace("200", "500"), SAMPLE.replace("200", "\"200\""),
                SAMPLE.replace("\"cn\"", "\"us\""), SAMPLE.replace("中国", "示例"),
                SAMPLE.replace("江苏", "香港"), SAMPLE.replace("江苏", "澳门"), SAMPLE.replace("江苏", "台湾"),
                SAMPLE.replace("江苏", ""), SAMPLE.replace("南京", ""), SAMPLE.replace("南京", "123.0"),
                SAMPLE.replace("\"南京\"", "null"), SAMPLE.replace("\"南京\"", "{}"),
                SAMPLE.replace("\"ip\":\"example\"", "\"ip_type\":\"IDC\""),
                SAMPLE.replace("\"ip\":\"example\"", "\"ip_type\":\"unknown\"")}) {
            Reply bad = new Reply("");
            bad.body = raw.getBytes(StandardCharsets.UTF_8);
            rejected(bad);
        }
        Reply bad = new Reply("");
        bad.type = "text/html";
        rejected(bad);
        bad = new Reply("");
        bad.encoding = "gzip";
        rejected(bad);
        bad = new Reply("");
        bad.length = 4097;
        rejected(bad);
        bad = new Reply("");
        bad.body = new byte[4097];
        rejected(bad);
        bad = new Reply("");
        bad.length = bad.body.length + 1;
        rejected(bad);
        CookieHandler original = CookieHandler.getDefault();
        try {
            CookieHandler.setDefault(new CookieManager());
            Reply cookies = new Reply("");
            rejected(cookies);
            expect(!cookies.requested);
        } finally {
            CookieHandler.setDefault(original);
        }
        System.out.println("Passed " + checks + " offline network city checks.");
    }
}
