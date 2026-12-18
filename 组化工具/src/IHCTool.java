import com.sun.net.httpserver.*;
import ij.*;
import ij.gui.Roi;
import ij.process.*;
import ij.measure.*;
import ij.plugin.filter.ThresholdToSelection;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * 免疫组化（IHC）定量工具 —— 本地服务
 *
 * 全部图像计算由 ImageJ（lib/ij.jar）完成，对应菜单：
 *   File > Open
 *   Image > Color > Split Channels  →  Blue（DAB 棕染在蓝通道吸收最强、最暗）
 *   Image > Type > 8-bit
 *   Edit > Invert                    （明场：亮背景暗信号 → 转成亮对象）
 *   Image > Adjust > Auto Threshold  （AutoThresholder，13 种算法）
 *   Image > Adjust > Threshold → Create Selection（ThresholdToSelection）
 *   Analyze > Set Measurements / Measure（ImageStatistics）
 *
 * IOD = 反相图上阳性区的灰度积分 = Σ(255 − 蓝通道值)
 *     即染色越深 IOD 越大，方向与荧光一致。
 */
public class IHCTool {

    static final String APP = "免疫组化定量工具";
    static final String VER = "2026-12-09";
    static int PORT = 8775;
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
            System.out.println("[启动失败] 详情已写入 组化工具\\启动错误.txt，请把它发给开发者");
        }
    }

    static void start() throws Exception {
        System.setProperty("java.awt.headless", "true");
        Path base = Paths.get(System.getProperty("user.dir"));
        if (!Files.exists(base.resolve("web"))) {
            try {
                File c = new File(IHCTool.class.getProtectionDomain().getCodeSource().getLocation().toURI());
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

        server.createContext("/", guard(IHCTool::staticHandler));
        server.createContext("/api/ping", guard(IHCTool::pingHandler));
        server.createContext("/api/one", guard(IHCTool::analyzeHandler));
        server.createContext("/api/reone", guard(IHCTool::reoneHandler));
        server.createContext("/api/scan", guard(IHCTool::scanHandler));
        server.createContext("/api/export", guard(IHCTool::exportHandler));
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(2));
        server.start();

        String url = "http://127.0.0.1:" + PORT + "/";
        System.out.println("免疫组化定量工具已启动: " + url);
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

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    static String jsonError(Throwable e) {
        return "{\"ok\":false,\"error\":\"" + esc(e.toString()) + "\"}";
    }

    /**
     * 取指定颜色通道（Image > Color > Split Channels）。
     * 0 = Gray（直接灰度）、1 = Red、2 = Green、3 = Blue
     */
    static ImageProcessor pickChannel(ImagePlus imp, int ch) {
        ImageProcessor ip = imp.getProcessor();
        if (imp.getType() == ImagePlus.COLOR_RGB && ch >= 1 && ch <= 3) {
            byte[] bytes = ((ColorProcessor) ip).getChannel(ch);
            return new ByteProcessor(imp.getWidth(), imp.getHeight(), bytes, null);
        }
        if (ip instanceof ColorProcessor) return ip.convertToByte(true);
        return ip;
    }

    static String channelName(int ch) {
        switch (ch) {
            case 1: return "Red通道";
            case 2: return "Green通道";
            case 3: return "Blue通道";
            default: return "灰度";
        }
    }

    static int channelOf(String s) {
        if (s == null) return 3;             // 组化默认 Blue
        switch (s.toUpperCase()) {
            case "R": case "RED": return 1;
            case "G": case "GREEN": return 2;
            case "B": case "BLUE": return 3;
            case "A": case "GRAY": return 0;
            default: return 3;
        }
    }

    /** 核心：反相 → 阈值 → 选区 → 测量 */
    static String measure(ImageProcessor chan, String name, String algo, String chName) {
        // Edit > Invert：明场亮背景 → 暗背景亮对象，与荧光口径统一
        ImageProcessor work = chan.convertToByte(true).duplicate();
        work.invert();

        double thr;
        if (algo.startsWith("Fixed")) {
            thr = Double.parseDouble(algo.substring(5));
            thr = Math.max(0, Math.min(255, thr));
            work.setThreshold(thr, 255, ImageProcessor.NO_LUT_UPDATE);
        } else {
            work.setAutoThreshold(algo, true, ImageProcessor.NO_LUT_UPDATE);
            thr = work.getMinThreshold();
            if (thr == ImageProcessor.NO_THRESHOLD) {
                return "{\"ok\":false,\"error\":\"该算法在此图上无法给出阈值\"}";
            }
        }

        Roi roi = new ThresholdToSelection().convert(work);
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
        double iod = area * mean;            // 反相图上的 IntDen

        return String.format(Locale.US,
                "{\"ok\":true,\"name\":\"%s\",\"algo\":\"%s\",\"channel\":\"%s\",\"w\":%d,\"h\":%d,"
                        + "\"thr\":%.1f,\"area\":%.0f,\"mean\":%.2f,\"min\":%.0f,\"max\":%.0f,"
                        + "\"iod\":%.1f,\"whole\":%.0f,\"pct\":%.4f,\"perArea\":%.6f}",
                esc(name), esc(algo), esc(chName), work.getWidth(), work.getHeight(),
                thr, area, mean, min, max, iod, whole, area / whole * 100, iod / whole);
    }

    // ---------------- 单张图（浏览器上传） ----------------
    static void analyzeHandler(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { send(ex, 405, "text/plain", "".getBytes()); return; }
        String rawName = ex.getRequestHeaders().getFirst("X-File-Name");
        String name = rawName == null ? "image" : URLDecoder.decode(rawName, "UTF-8");
        String algo = ex.getRequestHeaders().getFirst("X-Algo");
        if (algo == null || algo.isEmpty()) algo = "Default";
        int ch = channelOf(ex.getRequestHeaders().getFirst("X-Channel"));

        byte[] data = ex.getRequestBody().readAllBytes();
        String json;
        Path tmp = null;
        ImagePlus imp = null;
        try {
            String lower = name.toLowerCase();
            String ext = lower.endsWith(".png") ? ".png"
                    : (lower.endsWith(".tif") || lower.endsWith(".tiff")) ? ".tif" : ".jpg";
            try {
                tmp = Files.createTempFile("ihc_", ext);
            } catch (IOException noTemp) {
                // 企业电脑常把 TEMP 重定向到不可写目录，退回程序自身目录
                tmp = Files.createTempFile(Paths.get(".").toAbsolutePath(), "ihc_", ext);
            }
            Files.write(tmp, data);
            imp = IJ.openImage(tmp.toAbsolutePath().toString());
            if (imp == null) { json = "{\"ok\":false,\"error\":\"无法读取图片\"}"; }
            else {
                json = measure(pickChannel(imp, ch), name, algo, channelName(ch));
            }
        } catch (Throwable e) {
            json = jsonError(e);
        } finally {
            if (imp != null) imp.flush();
            if (tmp != null) { try { Files.deleteIfExists(tmp); } catch (IOException ignore) { } }
        }
        send(ex, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------- 按路径 + 指定阈值重算 ----------------
    static void reoneHandler(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { send(ex, 405, "text/plain", "".getBytes()); return; }
        String json;
        try {
            String path = URLDecoder.decode(ex.getRequestHeaders().getFirst("X-Path"), "UTF-8");
            double thr = Double.parseDouble(ex.getRequestHeaders().getFirst("X-Thr"));
            int ch = channelOf(ex.getRequestHeaders().getFirst("X-Channel"));
            ImagePlus imp = IJ.openImage(path);
            if (imp == null) { json = "{\"ok\":false,\"error\":\"无法读取图片\"}"; return; }
            try {
                String r = measure(pickChannel(imp, ch), new File(path).getName(),
                        "Fixed" + (int) thr, channelName(ch));
                json = r.replaceFirst("^\\{\"ok\":true,",
                        "{\"ok\":true,\"path\":\"" + esc(path.replace("\\", "/")) + "\",");
            } finally {
                imp.flush();
            }
        } catch (Throwable e) {
            json = jsonError(e);
        }
        send(ex, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------- 扫描本地文件夹 ----------------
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

    static void scanHandler(HttpExchange ex) throws IOException {
        boolean isGet = "GET".equalsIgnoreCase(ex.getRequestMethod());
        if (!isGet && !"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            send(ex, 405, "text/plain", "".getBytes()); return;
        }
        // POST 走请求头；GET 走 query（某些安全软件会拦 POST，作为降级通道）
        String dirRaw, algoRaw, chanRaw;
        if (isGet) {
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            dirRaw = q.get("dir"); algoRaw = q.get("algo"); chanRaw = q.get("chan");
        } else {
            dirRaw = ex.getRequestHeaders().getFirst("X-Dir");
            algoRaw = ex.getRequestHeaders().getFirst("X-Algo");
            chanRaw = ex.getRequestHeaders().getFirst("X-Channel");
        }
        String algo = (algoRaw == null || algoRaw.isEmpty()) ? "Default" : algoRaw;
        int ch = channelOf(chanRaw);

        String json;
        try {
            String dir = URLDecoder.decode(dirRaw == null ? "" : dirRaw, "UTF-8").trim();
            json = scan(dir, algo, ch);
        } catch (Throwable e) {
            json = jsonError(e);
        }
        send(ex, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    static String scan(String dir, String algo, int ch) {
        File root = new File(dir);
        if (!root.isDirectory()) return "{\"ok\":false,\"error\":\"路径不存在或不是文件夹\"}";

        List<Object[]> jobs = new ArrayList<>();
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

            for (File f : imgs) {
                String name = f.getName();
                String sample = name.replaceAll("(?i)\\.(jpe?g|tiff?|png|bmp)$", "");
                ImagePlus imp = IJ.openImage(f.getAbsolutePath());
                if (imp == null) { fail++; continue; }
                try {
                    String r = measure(pickChannel(imp, ch), name, algo, channelName(ch));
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

    // ---------------- 导出 xlsx ----------------
    static void exportHandler(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { send(ex, 405, "text/plain", "".getBytes()); return; }
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String fname = ex.getRequestHeaders().getFirst("X-Save-Name");
        if (fname == null) fname = "组化数据";
        fname = URLDecoder.decode(fname, "UTF-8");
        int headerRow = 1;                     // 组化模板：第 1 行 IHC，第 2 行表头
        String hdr = ex.getRequestHeaders().getFirst("X-Header-Row");
        if (hdr != null) { try { headerRow = Integer.parseInt(hdr); } catch (Exception ignore) { } }

        List<String[]> rows = new ArrayList<>();
        for (String line : body.split("\n")) {
            if (line.isEmpty()) continue;
            rows.add(line.split("\t", -1));
        }
        byte[] xlsx = Xlsx.build(rows, "IHC", headerRow);

        ex.getResponseHeaders().set("Content-Type",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        ex.getResponseHeaders().set("Content-Disposition",
                "attachment; filename=\"result.xlsx\"; filename*=UTF-8''"
                        + URLEncoder.encode(fname + ".xlsx", "UTF-8"));
        ex.sendResponseHeaders(200, xlsx.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(xlsx); }
    }
}
