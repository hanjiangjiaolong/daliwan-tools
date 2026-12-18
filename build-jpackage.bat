@echo off
setlocal enabledelayedexpansion
chcp 936 >nul
cd /d "%~dp0"

REM ============================================================
REM  jpackage 打包：普通 JVM + 自带运行时，产出 dist\daliwan_tool\大力丸.exe
REM
REM  用法：
REM    build-jpackage.bat            完整打包并压缩
REM    build-jpackage.bat nopause    不暂停（脚本/CI 用）
REM
REM  需要：JDK 25+（Stirling 引擎按 Java 25 编译；脚本会自动找）+ Maven
REM  不需要：GraalVM / VS Build Tools / WiX
REM  无 WiX 时 jpackage 只能出 app-image（目录形态），不能出安装器；
REM  目录形态照样是绿色版，整个文件夹拷走或压缩即可。
REM ============================================================

set "NO_PAUSE=0"
:parse_args
if "%~1"=="" goto args_done
if /i "%~1"=="nopause" set "NO_PAUSE=1"
shift
goto parse_args
:args_done

REM ---------- 定位 Maven ----------
set "MVN="
REM 先按 PATH / MAVEN_HOME 找，再退到本机已知安装位置——换机器时不用改脚本
for %%i in (mvn.cmd) do if not "%%~$PATH:i"=="" set "MVN=%%~$PATH:i"
if not defined MVN if defined MAVEN_HOME if exist "%MAVEN_HOME%\bin\mvn.cmd" set "MVN=%MAVEN_HOME%\bin\mvn.cmd"
if not defined MVN if defined M2_HOME if exist "%M2_HOME%\bin\mvn.cmd" set "MVN=%M2_HOME%\bin\mvn.cmd"
if not defined MVN if exist "D:/soft/apache-maven-3.9.6/bin/mvn.cmd" set "MVN=D:/soft/apache-maven-3.9.6/bin/mvn.cmd"
if not defined MVN if exist "D:/soft/apache-maven-3.9.9/bin/mvn.cmd" set "MVN=D:/soft/apache-maven-3.9.9/bin/mvn.cmd"
if not defined MVN (
    echo [错误] 未找到 Maven，请编辑脚本里的 MVN 变量
    goto fail
)

REM ---------- 定位带 jpackage 的 JDK ----------
set "JDK="
REM  引擎要求 Java 25+：优先找 JDK 25.x（GraalVM / Temurin / Oracle 皆可）。
for /d %%d in ("C:\Program Files\Eclipse Adoptium\jdk-25*") do (
    if exist "%%d\bin\jpackage.exe" set "JDK=%%d"
)
for /d %%a in ("D:\soft\graalvm-jdk-25*") do for /d %%d in ("%%a\graalvm-jdk-25*") do (
    if exist "%%d\bin\jpackage.exe" set "JDK=%%d"
)
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\jpackage.exe" set "JDK=%JAVA_HOME%"
if not defined JDK for /d %%d in ("C:\Program Files\Eclipse Adoptium\jdk-*") do (
    if exist "%%d\bin\jpackage.exe" set "JDK=%%d"
)
if not defined JDK for /d %%d in ("C:\Program Files\Java\jdk-*") do (
    if exist "%%d\bin\jpackage.exe" set "JDK=%%d"
)
if not defined JDK (
    echo [错误] 未找到带 jpackage 的 JDK（建议 JDK 25 及以上，Stirling 引擎需要 Java 25）
    goto fail
)

echo 使用 Maven: %MVN%
echo 使用 JDK  : %JDK%
REM  maven 编译也必须用同一个 JDK：Stirling 按 Java 25 编译，用 21 会直接报错
set "JAVA_HOME=%JDK%"
set "PATH=%JDK%\bin;%PATH%"


REM ---------- 1/4 可执行 jar ----------
echo [1/4] 打可执行 jar（maven-shade，含全部依赖与 JavaFX 原生库）...
call "%MVN%" -B package -DskipTests
if errorlevel 1 goto fail
if not exist "target\daliwan_tool.jar" (
    echo [错误] 未生成 target\daliwan_tool.jar
    goto fail
)

REM ---------- 2/4 精简运行时 ----------
echo [2/4] jlink 生成精简运行时（选定模块 + 中文语言包 + 压缩）...

if exist "target\runtime" rmdir /s /q "target\runtime"

REM 模块集合：jdeps --print-module-deps 结果 + 实测 OcrSmoke/PdfSmoke/UiCheck 验证过

REM   java.desktop       Stirling / PDFBox / JavaFX Prism 都要系统 AWT

REM   java.sql(+rowset)  Stirling 表格转换 引用了 javax.sql.rowset

REM   jdk.charsets       GBK/GB18030 编码，缺了系统默认编码就回退成 ISO-8859-1

REM   jdk.unsupported    Unsafe（fesod 的 cglib、JavaFX 都用）

REM   jdk.localedata     配合 --include-locales=zh,en：全部语言包约 30MB，只留中英文约 2MB

REM 去掉的两个：java.naming（JNDI）与 jdk.zipfs（zip 当文件系统用）——jdeps 没要求，
REM 实际转换冒烟（Office → PDF、PDF → 四种 Office、xlsx 写出）也不需要它们。
REM 不用 java.se 聚合模块：它会连带拉进 java.rmi / java.net.http / java.instrument 等用不到的东西

"%JDK%\bin\jlink.exe" --add-modules java.base,java.desktop,java.logging,java.xml,java.datatransfer,java.prefs,java.management,java.sql,java.sql.rowset,java.security.jgss,java.xml.crypto,jdk.charsets,jdk.unsupported,jdk.crypto.ec,jdk.localedata ^
    --include-locales=zh,en --compress=2 ^
    --output target\runtime --strip-debug --no-header-files --no-man-pages

if errorlevel 1 goto fail

REM GraalVM 自带的 JVMCI 编译器（bin\jvmcicompiler.dll，42 MB）用不上：
REM 删掉它 runtime 直接小掉三分之一，配合 -XX:-UseJVMCICompiler 让 JIT 走回 C2，功能不受影响。
if exist "target\runtime\bin\jvmcicompiler.dll" del /q "target\runtime\bin\jvmcicompiler.dll"
if exist "target\runtime\lib\jvm.lib" del /q "target\runtime\lib\jvm.lib"

REM ---------- 3/4 jpackage ----------
echo [3/4] jpackage 生成应用目录...
if exist "target\pkg" rmdir /s /q "target\pkg"
mkdir "target\pkg"
copy /y "target\daliwan_tool.jar" "target\pkg\" >nul
if exist "dist" rmdir /s /q "dist"
"%JDK%\bin\jpackage.exe" --type app-image ^
    --name daliwan_tool --app-version 1.0.0 --vendor daliwan_tool ^
    --description "大力丸：本地运行的 JavaFX 工具箱" ^
    --dest dist --input target\pkg ^
    --main-jar daliwan_tool.jar --main-class com.daliwan.tool.Launcher ^
    --runtime-image target\runtime ^
    --icon src\windows\assets\icon.ico ^
    --java-options "-Dfile.encoding=UTF-8 --enable-native-access=ALL-UNNAMED -XX:+UnlockExperimentalVMOptions -XX:-UseJVMCICompiler"
if errorlevel 1 goto fail
REM ---------- 3.1 随包分发许可证 ----------
REM Apache-2.0 要求附带 LICENSE 与 NOTICE；AVIF 解码库是 LGPL-3.0，还要带上
REM 它和 libavif / libdav1d 的许可文本，用户才可能「替换成自己编译的版本」。
copy /y "LICENSE" "dist\daliwan_tool\" >nul
copy /y "NOTICE" "dist\daliwan_tool\" >nul
if exist "licenses" xcopy /e /i /y "licenses" "dist\daliwan_tool\licenses" >nul
if not exist "dist\daliwan_tool\NOTICE" (
    echo [错误] NOTICE 没有复制进 dist，许可证不完整
    goto fail
)

if not exist "dist\daliwan_tool\daliwan_tool.exe" (
    echo [错误] dist\daliwan_tool\daliwan_tool.exe 未生成
    goto fail
)

REM exe 改成中文名「大力丸」：jpackage 没有单独的 exe 名参数，--name 同时决定目录名，
REM 而中文目录在个别工具里容易出编码问题，所以目录保持 ASCII，只把 exe（和它同名的
REM cfg）改掉 —— 启动器是按 exe 自己的文件名去找 app\<同名>.cfg 的，两个必须一起改。
ren "dist\daliwan_tool\daliwan_tool.exe" "大力丸.exe"
ren "dist\daliwan_tool\app\daliwan_tool.cfg" "大力丸.cfg"
if not exist "dist\daliwan_tool\大力丸.exe" (
    echo [错误] exe 改名为 大力丸.exe 失败
    goto fail
)

REM ---------- 4/4 压缩 ----------
set ZIP_OUT=release\daliwan_tool-windows-x64.zip
echo [4/4] 压缩为 %ZIP_OUT% ...
if not exist release mkdir release
set ZIP_OK=0
REM Windows 上 python 经常是应用商店的占位程序：where 找得到，一执行却什么都不做，
REM 压缩包因此静默消失。这里先真跑一句命令确认可用，不行就退回系统自带的 tar。
python -c "import zipfile" >nul 2>nul
if not errorlevel 1 (
    python tools\zip_app.py
    if not errorlevel 1 set ZIP_OK=1
)
if "%ZIP_OK%"=="0" (
    echo [提示] 没找到可用的 python，改用系统自带的 tar 压缩
    if exist "%ZIP_OUT%" del /q "%ZIP_OUT%"
    pushd dist
    tar -a -c -f "..\%ZIP_OUT%" daliwan_tool
    popd
    if not errorlevel 1 set ZIP_OK=1
)
if "%ZIP_OK%"=="0" (
    echo [警告] 压缩失败：可以手动把 dist\daliwan_tool 整个目录压成 zip 分发
) else (
    for %%F in ("%ZIP_OUT%") do echo           压缩包 %ZIP_OUT%，%%~zF 字节（超过 100 MB 传不上 Gitee）
)

echo.
echo 打包完成：dist\daliwan_tool\大力丸.exe
echo           （整个 dist\daliwan_tool 目录拷走即可运行，无需安装）
echo.
if "%NO_PAUSE%"=="1" exit /b 0
pause
exit /b 0

:fail
echo.
echo [失败] 打包中断
if "%NO_PAUSE%"=="1" exit /b 1
pause
exit /b 1
