import com.sun.net.httpserver.*;
import ij.*;
import ij.process.*;
import ij.measure.*;
import ij.plugin.filter.ThresholdToSelection;
import ij.process.AutoThresholder;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * 荧光组化定量工具 —— 本地服务
 *
 * 所有图像计算由 ImageJ（lib/ij.jar）完成：
 *   Image > Color > Split Channels → Red
 *   Image > Type > 8-bit
 *   Image > Adjust > Auto Threshold（AutoThresholder，16 种算法）
 *   Image > Adjust > Threshold → Create Selection
 *   Analyze > Set Measurements / Measure（ImageStatistics）
 */
public class ToolApp {

    static final String APP = "荧光定量工具";
    static final String VER = "2026-12-09";
    static int PORT = 8765;
    static Path WEB;

    public static void main(String[] args) {
        try {
            start();
        } catch (Throwable t) {
            t.printStackTrace();
            try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(
                    new FileOutputStream("启动错误.txt"), StandardCharsets.UTF_8))) {
                t.printStackTrace(pw);
            } catch (Exception ignore) { }
            System.out.println();
            System.out.println("[启动失败] 详情已写入 工具\\启动错误.txt，请把它发给开发者");
        }
    }

    static void start() throws Exception {
        System.setProperty("java.awt.headless", "true");
        Path base = Paths.get(System.getProperty("user.dir"));
        if (!Files.exists(base.resolve("web"))) {
            try {
                File c = new File(ToolApp.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                base = c.getParentFile().toPath();
            } catch (Exception ignore) { }
        }
        WEB = base.resolve("web").toAbsolutePath().normalize();

        HttpServer server = null;
        for (int p = PORT; p < PORT + 30 && server == null; p++) {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", p), 0);
                PORT = p;
            } catch (Exception ignore) { }
        }
        if (server == null) { System.err.println("端口被占用"); return; }

        server.createContext("/", guard(ToolApp::staticHandler));
        server.createContext("/api/ping", guard(ToolApp::pingHandler));
        server.createContext("/api/one", guard(ToolApp::analyzeHandler));
        server.createContext("/api/reone", guard(ToolApp::reoneHandler));
        server.createContext("/api/scan", guard(ToolApp::scanHandler));
        server.createContext("/api/export", guard(ToolApp::exportHandler));
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(2));
        server.start();

        String url = "http://127.0.0.1:" + PORT + "/";
        System.out.println("荧光定量工具已启动: " + url);
        System.out.println("关闭本窗口即退出工具。");
        openBrowser(url);
    }

    static void openBrowser(String url) {
        try {
            Runtime.getRuntime().exec(new String[]{"cmd", "/c", "start", "", url});
        } catch (Exception ignore) { }
    }

    // ---------------- 静态文件 ----------------
    static void staticHandler(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (path.equals("/")) path = "/index.html";
        Path f = WEB.resolve(path.substring(1)).normalize();
        if (!f.startsWith(WEB) || !Files.exists(f)) { send(ex, 404, "text/plain", "not found".getBytes()); return; }
        ex.getResponseHeaders().set("Cache-Control", "no-store, no-cache, must-revalidate");
        ex.getResponseHeaders().set("Pragma", "no-cache");
        String ct = path.endsWith(".css") ? "text/css; charset=utf-8"
                : path.endsWith(".js") ? "application/javascript; charset=utf-8"
                : path.endsWith(".html") ? "text/html; charset=utf-8" : "application/octet-stream";
        send(ex, 200, ct, Files.readAllBytes(f));
    }

    static void send(HttpExchange ex, int code, String ct, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", ct);
        ex.sendResponseHeaders(code, body.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(body); }
    }

    static Map<String, String> query(String raw) throws UnsupportedEncodingException {
        Map<String, String> m = new HashMap<>();
        if (raw == null || raw.isEmpty()) return m;
        for (String kv : raw.split("&")) {
            int i = kv.indexOf('=');
            String k = i < 0 ? kv : kv.substring(0, i);
            String v = i < 0 ? "" : kv.substring(i + 1);
            m.put(URLDecoder.decode(k, "UTF-8"), URLDecoder.decode(v, "UTF-8"));
        }
        return m;
    }

    /** 兜底：任何未捕获异常都转成 JSON 返回，避免浏览器只看到"失败" */
    interface Body { void run(HttpExchange ex) throws Exception; }

    static HttpHandler guard(Body body) {
        return ex -> {
            try {
                body.run(ex);
            } catch (Throwable t) {
                logError(t);
                try {
                    String msg = t.getClass().getSimpleName() + ": "
                            + (t.getMessage() == null ? "" : t.getMessage());
                    byte[] b = ("{\"ok\":false,\"error\":\"" + esc(msg) + "\"}")
                            .getBytes(StandardCharsets.UTF_8);
                    ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                    ex.sendResponseHeaders(200, b.length);
                    try (OutputStream os = ex.getResponseBody()) { os.write(b); }
                } catch (Throwable ignore) { }
            } finally {
                try { ex.close(); } catch (Throwable ignore) { }
            }
        };
    }

    static void logError(Throwable t) {
        try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(
                new FileOutputStream("错误日志.txt", true), StandardCharsets.UTF_8))) {
            pw.println("[" + new java.util.Date() + "]");
            t.printStackTrace(pw);
        } catch (Throwable ignore) { }
    }

    /** 自检：返回进程信息，并真跑一次 ImageJ 阈值，确认内核可用 */
    static void pingHandler(HttpExchange ex) throws Exception {
        String ij;
        try {
            byte[] px = new byte[64 * 64];
            for (int i = 0; i < px.length; i++) px[i] = (byte) (i % 256);
            ByteProcessor bp = new ByteProcessor(64, 64, px, null);
            bp.setAutoThreshold("Default", true, ImageProcessor.NO_LUT_UPDATE);
            ij = "ImageJ OK, 测试阈值=" + (int) bp.getMinThreshold();
        } catch (Throwable t) {
            ij = "ImageJ 异常: " + t;
        }
        Runtime rt = Runtime.getRuntime();
        String json = String.format(Locale.US,
                "{\"ok\":true,\"app\":\"%s\",\"ver\":\"%s\",\"port\":%d,\"java\":\"%s\","
                        + "\"maxMemMB\":%d,\"freeMemMB\":%d,\"imagej\":\"%s\",\"dir\":\"%s\"}",
                APP, VER, PORT, esc(System.getProperty("java.version")),
                rt.maxMemory() >> 20, rt.freeMemory() >> 20, esc(ij), esc(WEB.toString()));
        send(ex, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------- 按路径 + 指定阈值重算（手动调阈值用） ----------------
    static void reoneHandler(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { send(ex, 405, "text/plain", "".getBytes()); return; }
        String json;
        try {
            String path = URLDecoder.decode(ex.getRequestHeaders().getFirst("X-Path"), "UTF-8");
            double thr = Double.parseDouble(ex.getRequestHeaders().getFirst("X-Thr"));
            String chan = ex.getRequestHeaders().getFirst("X-Channel");
            ImagePlus imp = IJ.openImage(path);
            if (imp == null) { json = "{\"ok\":false,\"error\":\"无法读取图片\"}"; return; }
            try {
                ImageProcessor base;
                if (imp.getType() == ImagePlus.COLOR_RGB && !"A".equals(chan)) {
                    byte[] red = ((ColorProcessor) imp.getProcessor()).getChannel(1);
                    base = new ByteProcessor(imp.getWidth(), imp.getHeight(), red, null);
                } else {
                    base = imp.getProcessor();
                }
                String r = measure(base.convertToByte(true), new File(path).getName(), "Fixed" + thr, "Red通道");
                json = r.replaceFirst("^\\{\"ok\":true,", "{\"ok\":true,\"path\":\"" + esc(path.replace("\\", "/")) + "\",");
            } finally {
                imp.flush();
            }
        } catch (Throwable e) {
            json = "{\"ok\":false,\"error\":\"" + esc(e.toString()) + "\"}";
        }
        send(ex, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------- 扫描本地文件夹 ----------------
    static void scanHandler(HttpExchange ex) throws IOException {
        boolean isGet = "GET".equalsIgnoreCase(ex.getRequestMethod());
        if (!isGet && !"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            send(ex, 405, "text/plain", "".getBytes()); return;
        }
        // POST 走请求头；GET 走 query（个别安全软件会拦 POST，作为降级通道）
        String dirRaw, algo, chan;
        if (isGet) {
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            dirRaw = q.get("dir"); algo = q.get("algo"); chan = q.get("chan");
        } else {
            dirRaw = ex.getRequestHeaders().getFirst("X-Dir");
            algo = ex.getRequestHeaders().getFirst("X-Algo");
            chan = ex.getRequestHeaders().getFirst("X-Channel");
        }
        if (algo == null || algo.isEmpty()) algo = "Default";
        if (chan == null || chan.isEmpty()) chan = "M";
        String json;
        try {
            String dir = URLDecoder.decode(dirRaw == null ? "" : dirRaw, "UTF-8").trim();
            json = scan(dir, algo, chan);
        } catch (Throwable e) {
            json = "{\"ok\":false,\"error\":\"" + esc(e.toString()) + "\"}";
        }
        send(ex, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    static boolean isImage(String n) {
        String s = n.toLowerCase();
        return s.endsWith(".jpg") || s.endsWith(".jpeg") || s.endsWith(".tif")
                || s.endsWith(".tiff") || s.endsWith(".png") || s.endsWith(".bmp");
    }

    static String groupOf(String dirName) {
        if (dirName == null || dirName.isEmpty()) return "未分组";
        if (dirName.matches("(?i).*(对照|正常|control|ctrl|sham|vehicle).*")) return "1.对照组";
        if (dirName.matches("(?i).*(模型|model).*")) return "2.模型组";
        if (dirName.matches("(?i).*(治疗|treat|drug).*")) return "3.治疗组";
        return dirName.replaceFirst("^\\d+[.\\s\\-_]+", "");
    }

    static String scan(String dir, String algo, String chan) {
        File root = new File(dir);
        if (!root.isDirectory()) return "{\"ok\":false,\"error\":\"路径不存在或不是文件夹\"}";

        List<Object[]> jobs = new ArrayList<>();   // [File 文件夹, String 组名]
        File[] subs = root.listFiles(File::isDirectory);
        if (subs != null && subs.length > 0) {
            Arrays.sort(subs, Comparator.comparing(File::getName));
            for (File s : subs) jobs.add(new Object[]{s, groupOf(s.getName())});
        } else {
            jobs.add(new Object[]{root, groupOf(root.getName())});
        }

        StringBuilder arr = new StringBuilder("[");
        int ok = 0, fail = 0;
        for (Object[] job : jobs) {
            File folder = (File) job[0];
            String gname = (String) job[1];
            File[] imgs = folder.listFiles(f -> f.isFile() && isImage(f.getName()));
            if (imgs == null || imgs.length == 0) continue;
            Arrays.sort(imgs, Comparator.comparing(File::getName));

            // 按通道过滤：M = 只要 -M 图，R = 只要 -R 图；没有匹配则全用
            List<File> picked = new ArrayList<>();
            for (File f : imgs) {
                String n = f.getName().toUpperCase();
                if ("M".equals(chan) && n.matches(".*[-_]M\\.[A-Z]+$")) picked.add(f);
                else if ("R".equals(chan) && n.matches(".*[-_]R\\.[A-Z]+$")) picked.add(f);
            }
            if (picked.isEmpty()) picked.addAll(Arrays.asList(imgs));

            for (File f : picked) {
                String name = f.getName();
                String sample = name.replaceAll("(?i)\\.(jpe?g|tiff?|png|bmp)$", "")
                        .replaceAll("(?i)[-_](400|200|100)?[-_]?[BM RG]$", "")
                        .replaceAll("(?i)[-_][BM RG]$", "");
                ImagePlus imp = IJ.openImage(f.getAbsolutePath());
                if (imp == null) { fail++; continue; }
                try {
                    ImageProcessor base;
                    if (imp.getType() == ImagePlus.COLOR_RGB) {
                        if (!"A".equals(chan)) {
                            byte[] red = ((ColorProcessor) imp.getProcessor()).getChannel(1);
                            base = new ByteProcessor(imp.getWidth(), imp.getHeight(), red, null);
                        } else {
                            base = imp.getProcessor().convertToByte(true);
                        }
                    } else {
                        base = imp.getProcessor();
                    }
                    String r = measure(base.convertToByte(true), name, algo, "Red通道");
                    if (r.startsWith("{\"ok\":true")) {
                        arr.append(ok > 0 ? "," : "").append(r.replaceFirst("^\\{\"ok\":true,",
                                "{\"ok\":true,\"group\":\"" + esc(gname) + "\",\"sample\":\"" + esc(sample)
                                        + "\",\"path\":\"" + esc(f.getAbsolutePath().replace("\\", "/")) + "\","));
                        ok++;
                    } else fail++;
                } finally {
                    imp.flush();
                }
            }
        }
        arr.append("]");
        return "{\"ok\":true,\"count\":" + ok + ",\"fail\":" + fail + ",\"items\":" + arr + "}";
    }

    // ---------------- 单张图分析 ----------------
    static void analyzeHandler(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { send(ex, 405, "text/plain", "".getBytes()); return; }
        String rawName = ex.getRequestHeaders().getFirst("X-File-Name");
        String name = rawName == null ? "image" : URLDecoder.decode(rawName, "UTF-8");
        String algo = ex.getRequestHeaders().getFirst("X-Algo");
        if (algo == null || algo.isEmpty()) algo = "Default";
        boolean useRed = "R".equalsIgnoreCase(ex.getRequestHeaders().getFirst("X-Channel"));

        byte[] data = ex.getRequestBody().readAllBytes();
        String json;
        try {
            json = analyze(data, name, algo, useRed);
        } catch (Throwable e) {
            json = "{\"ok\":false,\"error\":\"" + esc(e.toString()) + "\"}";
        }
        send(ex, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    /** 严格走 ImageJ：打开 → 拆通道 → 8-bit → Auto Threshold → Create Selection → Measure */
    static String analyze(byte[] data, String name, String algo, boolean useRed) {
        Path tmp = null;
        ImagePlus imp = null;
        try {
            String lower = name.toLowerCase();
            String ext = lower.endsWith(".png") ? ".png"
                    : (lower.endsWith(".tif") || lower.endsWith(".tiff")) ? ".tif" : ".jpg";
            try {
                tmp = Files.createTempFile("ijq_", ext);
            } catch (IOException noTemp) {
                // 企业电脑常把 TEMP 重定向到不可写目录，退回程序自身目录
                tmp = Files.createTempFile(Paths.get(".").toAbsolutePath(), "ijq_", ext);
            }
            Files.write(tmp, data);
            imp = IJ.openImage(tmp.toAbsolutePath().toString());
            if (imp == null) return "{\"ok\":false,\"error\":\"无法读取图片\"}";

            // Image > Color > Split Channels → Red
            ImageProcessor base;
            if (imp.getType() == ImagePlus.COLOR_RGB) {
                if (useRed) {
                    byte[] red = ((ColorProcessor) imp.getProcessor()).getChannel(1);
                    base = new ByteProcessor(imp.getWidth(), imp.getHeight(), red, null);
                } else {
                    base = imp.getProcessor().convertToByte(true);
                }
            } else {
                base = imp.getProcessor();
            }
            // Image > Type > 8-bit
            ImageProcessor ip = base.convertToByte(true);
            return measure(ip, name, algo, imp.getType() == ImagePlus.COLOR_RGB && useRed ? "Red通道" : "灰度");
        } catch (IOException e) {
            return "{\"ok\":false,\"error\":\"" + esc(e.toString()) + "\"}";
        } finally {
            if (imp != null) imp.flush();
            if (tmp != null) { try { Files.deleteIfExists(tmp); } catch (IOException ignore) { } }
        }
    }

    static String measure(ImageProcessor ip, String name, String algo, String ch) {
        ImageProcessor work = ip.duplicate();
        double thr = 0;
        if (algo.startsWith("Fixed")) {
            thr = Double.parseDouble(algo.substring(5));
            work.setThreshold(thr, 255, ImageProcessor.NO_LUT_UPDATE);
        } else {
            work.setAutoThreshold(algo, true, ImageProcessor.NO_LUT_UPDATE);
            thr = work.getMinThreshold();
            if (thr == ImageProcessor.NO_THRESHOLD) {
                return "{\"ok\":false,\"error\":\"该算法在此图上无法给出阈值\"}";
            }
        }
        ij.gui.Roi roi = new ThresholdToSelection().convert(work);
        double area = 0, mean = 0, min = 0, max = 0;
        if (roi != null) {
            int opts = Measurements.AREA | Measurements.MEAN | Measurements.MIN_MAX
                    | Measurements.INTEGRATED_DENSITY;
            work.setRoi(roi);
            ImageStatistics st = ImageStatistics.getStatistics(work, opts, null);
            area = st.pixelCount;
            mean = st.mean;
            min = st.min;
            max = st.max;
            work.resetRoi();
        }
        double whole = (double) work.getWidth() * work.getHeight();
        double iod = area * mean;
        return String.format(Locale.US,
                "{\"ok\":true,\"name\":\"%s\",\"algo\":\"%s\",\"channel\":\"%s\",\"w\":%d,\"h\":%d,"
                        + "\"thr\":%.1f,\"area\":%.0f,\"mean\":%.2f,\"min\":%.0f,\"max\":%.0f,"
                        + "\"iod\":%.1f,\"whole\":%.0f,\"pct\":%.4f,\"perArea\":%.6f}",
                esc(name), esc(algo), esc(ch), work.getWidth(), work.getHeight(),
                thr, area, mean, min, max, iod, whole, area / whole * 100, iod / whole);
    }

    // ---------------- 导出 xlsx ----------------
    static void exportHandler(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { send(ex, 405, "text/plain", "".getBytes()); return; }
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String fname = ex.getRequestHeaders().getFirst("X-Save-Name");
        if (fname == null) fname = "荧光组化定量结果";
        fname = URLDecoder.decode(fname, "UTF-8");

        List<String[]> rows = new ArrayList<>();
        for (String line : body.split("\n")) {
            if (line.isEmpty()) continue;
            rows.add(line.split("\t", -1));
        }
        byte[] xlsx = Xlsx.build(rows, "定量结果");

        ex.getResponseHeaders().set("Content-Type",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        ex.getResponseHeaders().set("Content-Disposition",
                "attachment; filename=\"result.xlsx\"; filename*=UTF-8''" + URLEncoder.encode(fname + ".xlsx", "UTF-8"));
        ex.sendResponseHeaders(200, xlsx.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(xlsx); }
    }
}
