import ij.*;
import ij.process.*;
import ij.measure.*;
import ij.plugin.filter.ThresholdToSelection;
import ij.process.AutoThresholder;

import java.io.*;
import java.util.*;

/**
 * 荧光组化定量 —— 全部计算调用 ImageJ 自带实现，无任何自研算法。
 *
 * 等价操作链：
 *   File > Open                       IJ.openImage()
 *   Image > Color > Split Channels    ColorProcessor.getChannel(1)
 *   Image > Type > 8-bit              convertToByte(true)
 *   Image > Adjust > Auto Threshold   ip.setAutoThreshold(method, true, NO_LUT_UPDATE)
 *                                     → 直接调用 ij.process.AutoThresholder 的 16 种算法
 *   Image > Adjust > Threshold        Create Selection → ThresholdToSelection.convert()
 *   Analyze > Set Measurements        Measurements.AREA|MEAN|MIN_MAX|INTEGRATED_DENSITY
 *   Analyze > Measure                 ImageStatistics.getStatistics()
 *
 * 一次跑完全部 16 种阈值算法 + 固定阈值 25，便于对比选型。
 */
public class IJMulti {

    static final String[] GROUPS = {"1.对照组", "2.模型组", "3.治疗组"};
    static final String[] FOLDERS = {"1.正常", "2.模型", "3.治疗"};

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");

        String srcDir = args[0];
        String outCsv = args[1];
        String mode = args.length > 2 ? args[2] : "M";

        PrintWriter pw = new PrintWriter(new OutputStreamWriter(
                new FileOutputStream(outCsv), "UTF-8"));
        pw.println("分组,样本,图片,算法,Threshold,阳性面积Area(px),Mean,IntDen(IOD),%Area,IOD/待测面积");

        String[] methods = AutoThresholder.getMethods();

        for (int g = 0; g < GROUPS.length; g++) {
            File dir = new File(srcDir, FOLDERS[g]);
            File[] files = dir.listFiles((d, n) -> n.toLowerCase().endsWith("-r.jpeg")
                    || n.toLowerCase().endsWith("-m.jpeg"));
            if (files == null) { System.err.println("目录不存在: " + dir); continue; }
            Arrays.sort(files, Comparator.comparing(File::getName));

            for (File f : files) {
                String nm = f.getName().toLowerCase();
                if ("R".equals(mode) && !nm.endsWith("-r.jpeg")) continue;
                if ("M".equals(mode) && !nm.endsWith("-m.jpeg")) continue;

                ImagePlus imp = IJ.openImage(f.getAbsolutePath());
                if (imp == null) continue;

                ImageProcessor base;
                if (imp.getType() == ImagePlus.COLOR_RGB) {
                    byte[] red = ((ColorProcessor) imp.getProcessor()).getChannel(1);
                    base = new ByteProcessor(imp.getWidth(), imp.getHeight(), red, null);
                } else {
                    base = imp.getProcessor();
                }
                ImageProcessor ip = base.convertToByte(true);
                double whole = (double) ip.getWidth() * ip.getHeight();
                String sample = f.getName().replace("-400-R.jpeg", "").replace("-400-M.jpeg", "");

                // 16 种 ImageJ 自动阈值算法
                for (String m : methods) {
                    ImageProcessor work = ip.duplicate();
                    try {
                        work.setAutoThreshold(m, true, ImageProcessor.NO_LUT_UPDATE);
                    } catch (Exception e) {
                        continue;
                    }
                    double t = work.getMinThreshold();
                    if (t == ImageProcessor.NO_THRESHOLD) continue;
                    measureAndWrite(pw, GROUPS[g], sample, f.getName(), m, t, work, whole);
                }

                // 对照：固定阈值 25（手工拖滑块）
                ImageProcessor work = ip.duplicate();
                work.setThreshold(25, 255, ImageProcessor.NO_LUT_UPDATE);
                measureAndWrite(pw, GROUPS[g], sample, f.getName(), "Fixed25", 25, work, whole);

                imp.flush();
            }
        }
        pw.close();
        System.out.println("done -> " + outCsv);
    }

    static void measureAndWrite(PrintWriter pw, String group, String sample, String file,
                                String algo, double t, ImageProcessor ip, double whole) {
        ij.gui.Roi roi = new ThresholdToSelection().convert(ip);
        int opts = Measurements.AREA | Measurements.MEAN | Measurements.INTEGRATED_DENSITY;
        double area = 0, mean = 0;
        if (roi != null) {
            ip.setRoi(roi);
            ImageStatistics st = ImageStatistics.getStatistics(ip, opts, null);
            area = st.pixelCount;
            mean = st.mean;
            ip.resetRoi();
        }
        double intDen = area * mean;
        pw.printf(Locale.US, "%s,%s,%s,%s,%.1f,%.0f,%.2f,%.1f,%.4f,%.6f%n",
                group, sample, file, algo, t, area, mean, intDen, area / whole * 100, intDen / whole);
    }
}
