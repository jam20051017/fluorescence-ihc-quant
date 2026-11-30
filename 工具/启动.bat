@echo off
setlocal
cd /d "%~dp0"
chcp 936 >nul 2>nul
title 荧光组化定量工具 - ImageJ
echo.
echo   荧光组化定量工具（ImageJ 内核）
echo   ---------------------------------
echo   正在启动，浏览器稍后会自动打开
echo   关闭本窗口即退出工具
echo.

where java >nul 2>nul
if errorlevel 1 (
  echo   [错误] 找不到 java，请先安装 Java 21 并加入 PATH
  echo.
  pause
  exit /b 1
)

java -Dstdout.encoding=GBK -Dstderr.encoding=GBK --add-modules jdk.httpserver -cp "classes;lib\ij.jar" ToolApp

echo.
echo   [提示] 程序已退出，错误码 %errorlevel%
echo   若上一行不是 0，请把本窗口截图发给开发者
pause
