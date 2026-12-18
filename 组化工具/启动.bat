@echo off
setlocal
cd /d "%~dp0"
chcp 936 >nul 2>nul
title 免疫组化定量工具 - ImageJ
echo.
echo   免疫组化定量工具（开发模式，需系统 Java 21）
echo   ---------------------------------
echo.
where java >nul 2>nul
if errorlevel 1 (
  echo   [错误] 找不到 java，请先安装 Java 21 并加入 PATH
  echo.
  pause
  exit /b 1
)

java -Dstdout.encoding=GBK -Dstderr.encoding=GBK --add-modules jdk.httpserver -cp "classes;lib\ij.jar" IHCTool
echo.
echo   [提示] 程序已退出，错误码 %errorlevel%
pause
