import os, shutil, zipfile

ROOT = r'D:\code\荧光租化'
SRC = os.path.join(ROOT, '组化工具')
BUILD = os.path.join(ROOT, '_build_ihc')
DIST = os.path.join(BUILD, '免疫组化定量工具')
TOP = '免疫组化定量工具'
OUT = os.path.join(ROOT, '免疫组化定量工具.zip')

# ---------- 1. 组装 ----------
if os.path.exists(DIST):
    shutil.rmtree(DIST)
os.makedirs(DIST)
shutil.copytree(os.path.join(SRC, 'classes'), os.path.join(DIST, 'app'))
shutil.copytree(os.path.join(SRC, 'lib'), os.path.join(DIST, 'lib'))
shutil.copytree(os.path.join(SRC, 'web'), os.path.join(DIST, 'web'))
shutil.copytree(os.path.join(BUILD, 'runtime'), os.path.join(DIST, 'runtime'))

# ---------- 2. 启动.bat（GBK + CRLF） ----------
bat_lines = [
    '@echo off',
    'setlocal',
    'cd /d "%~dp0"',
    'chcp 936 >nul 2>nul',
    'title 免疫组化定量工具 - ImageJ',
    'echo.',
    'echo   免疫组化定量工具（ImageJ 内核）',
    'echo   ---------------------------------',
    'echo   正在启动，浏览器稍后会自动打开',
    'echo   关闭本窗口即退出工具',
    'echo.',
    '',
    'set "JAVA=%~dp0runtime\\bin\\java.exe"',
    'if not exist "%JAVA%" set "JAVA=java"',
    '',
    'if "%JAVA%"=="java" (',
    '  where java >nul 2>nul',
    '  if errorlevel 1 (',
    '    echo   [错误] 没有找到 Java 运行环境，请确认 runtime 文件夹完整',
    '    echo.',
    '    pause',
    '    exit /b 1',
    '  )',
    ')',
    '',
    '"%JAVA%" -Dstdout.encoding=GBK -Dstderr.encoding=GBK --add-modules jdk.httpserver '
    '-cp "app;lib\\ij.jar" IHCTool',
    '',
    'echo.',
    'echo   [提示] 程序已退出，错误码 %errorlevel%',
    'echo   若非 0，请把本窗口截图或 启动错误.txt 发给提供者',
    'pause',
]
bat = '\r\n'.join(bat_lines) + '\r\n'
open(os.path.join(DIST, '启动.bat'), 'w', encoding='gbk', newline='').write(bat)

# ---------- 3. 使用说明.txt ----------
readme = """免疫组化定量工具  使用说明
========================================

适用系统：Windows 64 位（Win7 / Win10 / Win11）


一、怎么启动
  双击「启动.bat」，浏览器会自动打开工具页面。
  窗口里如果显示了一行 http 地址，也可以手动复制到浏览器。
  关闭那个黑色窗口 = 退出工具。

  不需要安装 Java、不需要联网，解压即用。


二、怎么用
  方式一：把整个实验文件夹拖进虚线框，点「开始分析」。
  方式二：在输入框粘贴文件夹路径（例如 D:\\实验\\免疫组化），点「扫描并出表」。

  规则：一个子文件夹 = 一个分组。
        文件夹名里含「正常/对照」→ 1.对照组
        含「模型」→ 2.模型组
        含「治疗」→ 3.治疗组
        认不出来就用文件夹原名。

  出表后点「导出 Excel」，得到与「组化数据.xlsx」同样式的表：
        第 1 行 IHC
        第 2 行 表头（分组 / 阳性面积Area / 阳性光累计密度值IOD / 样本待测面积 / 阳性光累计密度值/待测面积）
        第 3 行起数据，E 列自动写 =C{n}/D{n}
        同一组只在第一行写组名，与模板一致。


三、算的是什么（全部走 ImageJ 菜单）
  取通道   Image > Color > Split Channels  →  Blue
           DAB 棕染在蓝通道吸收最强、最暗，因此 Blue 是组化的首选通道
           （若切片染色偏蓝紫，可改选 Green 或 Red）
  转8位    Image > Type > 8-bit
  反相     Edit > Invert
           明场是「亮背景 + 暗阳性」，反相后阳性变亮，与 ImageJ 默认阈值假设一致
  阈值     Image > Adjust > Auto Threshold（默认 Default 算法）
  测量     Analyze > Set Measurements / Measure

  阳性面积 Area = 阈值内像素数
  IOD           = 反相图上阳性区的灰度积分 = Σ(255 - 蓝通道值)
                  染色越深 IOD 越大，方向与荧光一致
  IOD/待测面积  = IOD 除以整图像素数，用于组间比较

  结果表里的「阈值」可以逐个改，改完自动重算，
  导出 Excel 用的是你改后的值。


四、常见问题
  1) 没弹出浏览器
     看命令行窗口里的地址，手动打开 http://127.0.0.1:8775/

  2) 提示端口被占用
     程序会自动换成 8776、8777，以窗口里打印的地址为准。

  3) 双击没反应 / 一闪就没
     看本目录下是否生成了「启动错误.txt」，有的话发给提供者。

  4) 阳性面积圈得太多 / 太少
     说明这张图的染色对比与默认算法不匹配。在结果表里手动调该张的「阈值」，
     调到阳性区基本被覆盖为止。也可以在上方换 Otsu、Triangle 等算法重跑。

  5) 苏木素复染太重，蓝核被算成阳性
     先在 Photoshop/ImageJ 里把蓝色调掉，或改用 Green / Red 通道试试。

  6) 杀毒软件报警
     这是本地 Java 程序，只监听本机 127.0.0.1，不联网、不上传任何数据。


  7) 点「开始分析」后一直显示「分析失败」
     页面会自动弹出一个红色提示框，里面写了具体原因和自检结果，照着做即可。
     最快的绕过办法：不用拖文件，直接在输入框粘贴图片所在文件夹路径
     （例如 D:\\实验\\免疫组化），点「扫描并出表」——这条路不经过浏览器上传，
     不受杀毒软件、浏览器插件影响。


  8) 页脚显示「后台服务未连接」
     说明黑色的命令行窗口已经关掉或崩了，重新双击「启动.bat」，再刷新页面。


五、目录结构
  启动.bat      双击运行
  app\\          程序本体
  lib\\ij.jar     ImageJ 内核（阈值与测量都在这里算）
  web\\          页面
  runtime\\      Java 运行环境（已内置，勿删）

版本：2026-12-09
"""
open(os.path.join(DIST, '使用说明.txt'), 'w', encoding='gbk', newline='').write(
    readme.replace('\n', '\r\n'))

# ---------- 4. 打包 ----------
if os.path.exists(OUT):
    os.remove(OUT)
n = 0
skip = {'_t.log', '_v.log', '启动错误.txt', '错误日志.txt',
        '_e2e.html', '_e2e_fail.html', '_selftest.html', '_selftest.jpg'}
with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for dp, dn, fn in os.walk(DIST):
        for f in fn:
            if f in skip:
                continue
            full = os.path.join(dp, f)
            z.write(full, os.path.join(TOP, os.path.relpath(full, DIST)))
            n += 1

print('files', n, 'MB', round(os.path.getsize(OUT) / 1024 / 1024, 1))
print('bat CRLF', open(os.path.join(DIST, '启动.bat'), 'rb').read().count(b'\r\n'))
