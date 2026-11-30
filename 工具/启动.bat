@echo off
chcp 65001 >nul
title 荧光组化定量工具 - ImageJ
cd /d "%~dp0"

echo.
echo   荧光组化定量工具（ImageJ 内核）
echo   ---------------------------------
echo   浏览器会自动打开 http://127.0.0.1:8765/
echo   如果没弹出，手动复制上面地址到浏览器。
echo   关闭本窗口即退出工具。
echo.

java --add-modules jdk.httpserver -cp "classes;lib\ij.jar" ToolApp

echo.
echo 工具已退出。
pause
