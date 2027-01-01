package skyfield.fabric;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Embedded WebSDR HTTP service (JDK built-in server, no external dependencies).
 * Started ONLY by an explicit in-game "开始总服务器" button; never auto-opens a browser.
 */
final class WebSdrHttpServer {
	private static HttpServer httpServer;
	private static ExecutorService executor;
	private static volatile boolean running;
	private static volatile int boundPort;
	private static String portalHtml;
	private static String sdrHtml;
	private static volatile String cachedLanHost;

	private WebSdrHttpServer() {
	}

	static boolean isRunning() {
		return running;
	}

	static int boundPort() {
		return boundPort;
	}

	static int activeSessionCount() {
		return WebSdrService.activeSessionCount();
	}

	/** Synchronized manual start. Returns null on success, or an error message for the in-game panel. */
	static synchronized String start(int requestedPort) {
		if (running) return null;
		// Clean up any stale partially-stopped instance.
		if (httpServer != null) {
			try { httpServer.stop(0); } catch (Throwable ignored) { }
			httpServer = null;
		}
		if (executor != null) {
			executor.shutdownNow();
			executor = null;
		}
		int basePort = requestedPort < 1024 || requestedPort > 65535 ? NetworkServerBlockEntity.DEFAULT_WEB_PORT : requestedPort;
		HttpServer created = null;
		int chosen = -1;
		for (int offset = 0; offset < 20; offset++) {
			int candidate = basePort + offset;
			if (candidate > 65535) break;
			try {
				created = HttpServer.create(new InetSocketAddress("0.0.0.0", candidate), 64);
				chosen = candidate;
				break;
			} catch (IOException e) {
				created = null;
			}
		}
		if (created == null) {
			return "端口 " + basePort + "–" + (basePort + 19) + " 均被占用，请换一个端口";
		}
		ExecutorService pool = Executors.newFixedThreadPool(16, r -> {
			Thread t = new Thread(r, "skyfield-websdr-http");
			t.setDaemon(true);
			return t;
		});
		try {
			created.createContext("/api/nodes", WebSdrHttpServer::handleNodes);
			created.createContext("/api/state", WebSdrHttpServer::handleState);
			created.createContext("/api/audio", WebSdrHttpServer::handleAudio);
			created.createContext("/sdr/", WebSdrHttpServer::handleSdr);
			created.createContext("/favicon.ico", ex -> sendBytes(ex, 204, "image/x-icon", new byte[0]));
			created.createContext("/", WebSdrHttpServer::handlePortal);
			created.setExecutor(pool);
			created.start();
			httpServer = created;
			executor = pool;
			boundPort = chosen;
			running = true;
			SkyfieldMod.LOGGER.info("Skyfield WebSDR global HTTP server started manually on 0.0.0.0:{}", chosen);
			return null;
		} catch (Throwable t) {
			created.stop(0);
			pool.shutdownNow();
			return "Web 服务启动异常：" + t.getClass().getSimpleName();
		}
	}

	static synchronized void stop() {
		running = false;
		boundPort = 0;
		if (httpServer != null) {
			try { httpServer.stop(0); } catch (Throwable ignored) { }
			httpServer = null;
		}
		if (executor != null) {
			executor.shutdownNow();
			executor = null;
		}
		WebSdrService.clearAll();
		SkyfieldMod.LOGGER.info("Skyfield WebSDR global HTTP server stopped");
	}

	private static void handlePortal(HttpExchange ex) throws IOException {
		try {
			String path = ex.getRequestURI().getPath();
			if (path == null) { sendBytes(ex, 404, "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8)); return; }
			// Direct shortcut: /192.168.20.14 or /sdr?ip=192.168.20.14 redirects to canonical /sdr/<ip>.
			if (path.matches("/\\d{1,3}(\\.\\d{1,3}){3}/?")) {
				String ip = path.substring(1).replace("/", "");
				ex.getResponseHeaders().set("Location", "/sdr/" + ip);
				sendBytes(ex, 302, "text/plain; charset=utf-8", new byte[0]);
				return;
			}
			if (path.equals("/sdr")) {
				Map<String, String> q = query(ex);
				String ip = q.getOrDefault("ip", "");
				if (!ip.isEmpty()) {
					ex.getResponseHeaders().set("Location", "/sdr/" + ip);
					sendBytes(ex, 302, "text/plain; charset=utf-8", new byte[0]);
					return;
				}
			}
			if (!path.equals("/") && !path.equals("/index.html")) {
				sendBytes(ex, 404, "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8));
				return;
			}
			sendBytes(ex, 200, "text/html; charset=utf-8", portalHtml().getBytes(StandardCharsets.UTF_8));
		} finally {
			ex.close();
		}
	}

	private static void handleSdr(HttpExchange ex) throws IOException {
		try {
			String path = ex.getRequestURI().getPath();
			String ip = path.substring("/sdr/".length()).replace("/", "").trim();
			if (ip.isEmpty()) {
				ip = query(ex).getOrDefault("ip", "").trim();
			}
			if (!isSafeIp(ip)) {
				ex.getResponseHeaders().set("Location", "/");
				sendBytes(ex, 302, "text/plain; charset=utf-8", new byte[0]);
				return;
			}
			String html = sdrHtml().replace("__SDR_IP__", ip);
			sendBytes(ex, 200, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
		} finally {
			ex.close();
		}
	}

	private static boolean isSafeIp(String ip) {
		if (ip == null || ip.length() < 7 || ip.length() > 15) return false;
		String[] parts = ip.split("\\.");
		if (parts.length != 4) return false;
		for (String p : parts) {
			try {
				int v = Integer.parseInt(p);
				if (v < 0 || v > 255) return false;
			} catch (NumberFormatException e) {
				return false;
			}
		}
		return true;
	}

	private static void handleNodes(HttpExchange ex) throws IOException {
		try {
			if (cachedLanHost == null) {
				String lan = null;
				try { lan = java.net.InetAddress.getLocalHost().getHostAddress(); } catch (Throwable ignored) { }
				cachedLanHost = lan == null || lan.startsWith("127.") ? "" : lan;
			}
			StringBuilder sb = new StringBuilder("{\"running\":true,\"port\":").append(boundPort)
				.append(",\"lanIp\":\"").append(cachedLanHost).append("\",\"nodes\":[");
			List<WebSdrService.PortalNode> nodes = WebSdrService.portalNodes();
			for (int i = 0; i < nodes.size(); i++) {
				WebSdrService.PortalNode n = nodes.get(i);
				if (i > 0) sb.append(',');
				sb.append('{')
					.append("\"ip\":\"").append(n.ip).append("\",")
					.append("\"hasModule\":").append(n.hasModule).append(',')
					.append("\"powered\":").append(n.powered).append(',')
					.append("\"antennaConnected\":").append(n.antennaConnected).append(',')
					.append("\"centerHz\":").append(n.centerHz).append(',')
					.append("\"spanHz\":").append(n.spanHz).append(',')
					.append("\"clients\":").append(n.clients).append(',')
					.append("\"posText\":\"").append(jsonEscape(n.posText)).append("\",")
					.append("\"dimension\":\"").append(jsonEscape(n.dimension)).append('"')
					.append('}');
			}
			sb.append("]}");
			sendBytes(ex, 200, "application/json; charset=utf-8", sb.toString().getBytes(StandardCharsets.UTF_8));
		} finally {
			ex.close();
		}
	}

	private static void handleState(HttpExchange ex) throws IOException {
		try {
			Map<String, String> q = query(ex);
			String ip = q.getOrDefault("ip", "");
			String sid = q.getOrDefault("session", "default");
			WebSdrService.PortalNode pn = WebSdrService.findNode(ip);
			if (pn == null || !running) {
				sendBytes(ex, 200, "application/json; charset=utf-8",
					"{\"ok\":false,\"error\":\"node_not_available\"}".getBytes(StandardCharsets.UTF_8));
				return;
			}
			WebSdrService.SessionRx s = WebSdrService.touchSession(ip, sid, q);
			double signalDbm = s != null ? s.lastSignalDbm : -130.0;
			double snrDb = s != null ? s.lastSnrDb : -20.0;
			boolean squelched = s != null && s.lastSquelched;
			String mode = s != null ? s.mode : pn.mode;
			long tuneHz = s != null ? s.tuneHz : pn.tuneHz;
			double[] spec = pn.spectrumDb;

			StringBuilder sb = new StringBuilder(8192);
			sb.append("{\"ok\":true")
				.append(",\"hasModule\":").append(pn.hasModule)
				.append(",\"powered\":").append(pn.powered)
				.append(",\"antennaConnected\":").append(pn.antennaConnected)
				.append(",\"online\":").append(pn.hasModule && pn.powered)
				.append(",\"centerHz\":").append(pn.centerHz)
				.append(",\"spanHz\":").append(pn.spanHz)
				.append(",\"tuneHz\":").append(tuneHz)
				.append(",\"mode\":\"").append(mode).append('"')
				.append(",\"signalDbm\":").append(String.format(java.util.Locale.ROOT, "%.1f", signalDbm))
				.append(",\"snrDb\":").append(String.format(java.util.Locale.ROOT, "%.1f", snrDb))
				.append(",\"squelched\":").append(squelched)
				.append(",\"clients\":").append(pn.clients)
				.append(",\"spectrum\":[");
			for (int i = 0; i < spec.length; i++) {
				if (i > 0) sb.append(',');
				sb.append(Math.round(spec[i]));
			}
			sb.append("]}");
			sendBytes(ex, 200, "application/json; charset=utf-8", sb.toString().getBytes(StandardCharsets.UTF_8));
		} finally {
			ex.close();
		}
	}

	private static void handleAudio(HttpExchange ex) throws IOException {
		try {
			if (!running) {
				sendBytes(ex, 204, "application/octet-stream", new byte[0]);
				return;
			}
			Map<String, String> q = query(ex);
			String ip = q.getOrDefault("ip", "");
			String sid = q.getOrDefault("session", "default");
			WebSdrService.SessionRx s = WebSdrService.findSession(ip, sid);
			if (s == null) {
				// Ensure session exists if audio request arrives before first state poll.
				s = WebSdrService.touchSession(ip, sid, null);
			}
			if (s == null) {
				sendBytes(ex, 204, "application/octet-stream", new byte[0]);
				return;
			}
			WebSdrService.touchAudio(ip, sid);
			byte[] pcm = null;
			try {
				pcm = s.pcmQueue.poll(450, TimeUnit.MILLISECONDS);
			} catch (InterruptedException ie) {
				Thread.currentThread().interrupt();
			}
			if (pcm == null || !running) {
				sendBytes(ex, 204, "application/octet-stream", new byte[0]);
				return;
			}
			sendBytes(ex, 200, "application/octet-stream", pcm);
		} finally {
			ex.close();
		}
	}

	private static Map<String, String> query(HttpExchange ex) {
		Map<String, String> out = new HashMap<>();
		String raw = ex.getRequestURI().getRawQuery();
		if (raw == null || raw.isEmpty()) return out;
		for (String pair : raw.split("&")) {
			int eq = pair.indexOf('=');
			if (eq <= 0) continue;
			try {
				String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
				String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
				out.put(k, v);
			} catch (IllegalArgumentException ignored) {
			}
		}
		return out;
	}

	private static void sendBytes(HttpExchange ex, int status, String contentType, byte[] body) throws IOException {
		ex.getResponseHeaders().set("Content-Type", contentType);
		ex.getResponseHeaders().set("Cache-Control", "no-store, no-cache, must-revalidate");
		ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
		if (status == 204 || status == 302) {
			ex.sendResponseHeaders(status, -1);
			return;
		}
		ex.sendResponseHeaders(status, body.length);
		try (OutputStream os = ex.getResponseBody()) {
			os.write(body);
		}
	}

	private static String portalHtml() {
		if (portalHtml == null) portalHtml = loadResource("/websdr/portal.html");
		return portalHtml;
	}

	private static String sdrHtml() {
		if (sdrHtml == null) sdrHtml = loadResource("/websdr/sdr.html");
		return sdrHtml;
	}

	private static String loadResource(String path) {
		try (InputStream in = WebSdrHttpServer.class.getResourceAsStream(path)) {
			if (in == null) return "<html><meta charset='utf-8'><body>缺少网页资源 " + path + "</body></html>";
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (Exception e) {
			return "<html><meta charset='utf-8'><body>网页资源读取失败</body></html>";
		}
	}

	private static String jsonEscape(String s) {
		return s.replace("\\", "\\\\").replace("\"", "\\\"");
	}
}
