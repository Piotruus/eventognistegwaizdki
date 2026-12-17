package pl.firestar.gwiazdki;

import com.sun.net.httpserver.HttpServer;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.util.concurrent.Executors;

/** Mini serwer HTTP: wystawia paczke zasobow zapakowana w plugin (pack.zip). */
final class PackServer {
    String url;
    String sha1;
    private HttpServer server;

    void start(Main plugin) throws Exception {
        byte[] data;
        try (InputStream in = plugin.getResource("pack.zip")) {
            if (in == null) throw new IllegalStateException("Brak pack.zip w pluginie");
            data = in.readAllBytes();
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-1").digest(data)) sb.append(String.format("%02x", b));
        sha1 = sb.toString();
        int port = plugin.getConfig().getInt("texturepack.port", 8123);
        String host = plugin.getConfig().getString("texturepack.adres", "").trim();
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/pack.zip", ex -> {
            ex.getResponseHeaders().add("Content-Type", "application/zip");
            ex.sendResponseHeaders(200, data.length);
            try (OutputStream out = ex.getResponseBody()) { out.write(data); }
        });
        server.setExecutor(Executors.newFixedThreadPool(2));
        server.start();
        url = "http://" + host + ":" + port + "/pack.zip";
        plugin.getLogger().info("Paczka zasobow wystawiona: " + url);
    }

    void stop() {
        if (server != null) server.stop(0);
    }
}
