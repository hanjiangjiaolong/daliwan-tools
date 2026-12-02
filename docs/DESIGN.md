# 设计与实现说明

> 这份文档放的是「为什么这么写」：目录结构、实现要点、已知限制。
> 日常上手看 [README](../README.md)，功能清单看 [FEATURES](FEATURES.md)。

---

## 目录结构

```
daliwan_tool/
├── pom.xml
├── run.bat                        源码方式启动
├── build-jpackage.bat             一键打包为绿色版 exe
├── README.md
├── tools/
│   ├── icon-source.png            图标源图（写实羊角锤产品图，白底）
│   ├── build_icons.py             图标打包流水线（抠除白底 + 合成蓝色圆角底 + 7 档 PNG + ICO）
│   ├── zip_app.py                 把 dist/daliwan_tool 压成分发包
│   ├── check_exe_icon.py          校验 exe 里嵌的图标与源图是否一致
│   └── *Smoke.java / *Check.java   文档转换、右键菜单、界面截图的命令行验证脚本（不参与打包）
├── docs/                          界面截图
└── src/
    ├── main/
    │   ├── java/com/daliwan/tool/
    │   │   ├── Launcher.java              启动入口（规避 classpath 下的组件缺失检查）
    │   │   ├── DaliwanApplication.java        JavaFX Application
    │   │   ├── core/                      纯逻辑，无 JavaFX 依赖，可单独测试
    │   │   │   ├── DigestService.java     文本 / 字节 / 文件流式摘要
    │   │   │   ├── HashAlgorithm.java     MD5 与 SHA 系列算法定义
    │   │   │   ├── HashResult.java        摘要结果与派生形式
    │   │   │   ├── JsonFormatter.java     JSON 格式化 / 压缩 / 校验
    │   │   │   ├── JsonTreeBuilder.java   JSON 解析为节点树
    │   │   │   ├── JsonDocument.java       可修改的 JSON 文档（删节点写回）
    │   │   │   ├── JsonTable.java          JSON 数组转表格、自动定位与候选枚举
    │   │   │   ├── XlsxExporter.java       表格写出 .xlsx（fesod，数字列自动转数值）
    │   │   │   ├── JsonTreeNode.java      树节点模型
    │   │   │   ├── JsonFormatException.java  带行列号的语法异常
    │   │   │   ├── IndentStyle.java       缩进风格
    │   │   │   ├── UrlCodec.java          表单与 RFC 3986 编码
    │   │   │   ├── SymmetricCipher.java   AES / DES / 3DES 加解密
    │   │   │   ├── CipherException.java   加解密异常
    │   │   │   ├── RsaService.java        RSA 密钥 / 加解密 / 签名
    │   │   │   ├── UnicodeCodec.java      Unicode 转义与还原
    │   │   │   ├── QrCodeService.java     二维码生成与识别
    │   │   │   ├── PngEncoder.java        极简 PNG 编码器（二维码保存用）
    │   │   │   ├── QrCodeException.java   二维码异常
    │   │   │   ├── RandomService.java     UUID 与随机字符串生成
    │   │   │   ├── TextDiff.java          Myers 行级差分 + 左右行对齐
    │   │   │   ├── ImageMetaService.java  图片元数据（EXIF / GPS / 尺寸）
    │   │   │   ├── ImageMetaStripper.java 去除元信息（JPEG/PNG/WebP/GIF 结构剪裁 + 重编码兜底）
    │   │   │   ├── AvifConverter.java     AVIF → JPG / PNG（ImageIO + libavif 原生 reader）
    │   │   │   ├── SvgToIcoConverter.java  SVG → ICO（jsvg 渲染七档尺寸 + 自写 ICO 容器）
    │   │   │   ├── OcrService.java        内置 RapidOCR（PP-OCRv4）识别
    │   │   │   ├── OcrException.java      OCR 异常
    │   │   │   ├── ToolSettings.java      界面偏好（导航隐藏项 / 主题 / 右键菜单）持久化
    │   │   │   ├── sql/                   MyBatis 日志还原 + SQL 美化
    │   │   │   │   ├── MybatisLogParser.java   解析 Preparing / Parameters（含集合展开）
    │   │   │   │   ├── SqlAssembler.java       按顺序替换 ?（跳过字符串与注释里的问号）
    │   │   │   │   ├── ParamValue.java         参数值 → SQL 字面量（类型决定引号）
    │   │   │   │   ├── SqlBeautifier.java      sql-formatter 封装 + 失败兜底
    │   │   │   │   ├── SqlHighlighter.java     语法着色分词（关键字 / 字符串 / 注释…）
    │   │   │   │   └── SqlDialect.java         方言枚举
    │   │   │   ├── doc/                   文档互转（Stirling topdf / core + PDFBox）
    │   │   │   ├── cli/                   命令行入口（右键菜单「转 PDF」「转 Word」…）
    │   │   │   │   ├── PdfCommand.java         解析 --to-pdf、批量转换并写日志
    │   │   │   │   ├── OfficeCommand.java      解析 --to-docx / --to-xlsx / --to-pptx / --to-txt
    │   │   │   │   ├── PdfImageCommand.java    解析 --to-image（PDF → 逐页 PNG）
    │   │   │   │   ├── ImagePdfCommand.java    解析 --image-to-pdf（图片 → 一份 PDF）
    │   │   │   │   ├── AvifCommand.java        解析 --avif-to-jpg / --avif-to-png
    │   │   │   │   ├── SvgCommand.java         解析 --svg-to-ico
    │   │   │   │   └── PdfResultDialog.java    右下角结果卡片（Swing 自绘，不拉 JavaFX）
    │   │   │   ├── ipc/
    │   │   │   │   └── InstanceBridge.java     本地套接字：请求（开关 + 文件）并到已开实例
    │   │   │   └── shell/
    │   │   │       ├── AppLauncher.java        解析当前程序的启动命令（exe / java -jar）
    │   │   │       ├── ContextMenuIntegration.java  右键菜单的注册表读写（多菜单项）
    │   │   │       └── Win11Menu.java          Win11 经典右键菜单开关与资源管理器重启
    │   │   ├── ui/
    │   │   │   ├── MainView.java          侧边导航与页面调度
    │   │   │   ├── HashPane.java          摘要页
    │   │   │   ├── RandomPane.java        UUID / 随机字符串页
    │   │   │   ├── Base64Pane.java        Base64 页
    │   │   │   ├── ImageBase64Pane.java    Base64 页的图片模式面板
    │   │   │   ├── UrlCodecPane.java      URL 编解码页
    │   │   │   ├── UnicodePane.java       Unicode 页
    │   │   │   ├── SymmetricCipherPane.java  对称加密页
    │   │   │   ├── RsaPane.java           RSA 页
    │   │   │   ├── TimestampPane.java     时间戳页
    │   │   │   ├── JsonPane.java          JSON 工具页（文本 / 树视图 / 表格切换）
    │   │   │   ├── JsonCodeArea.java      带行号与高亮的代码框
    │   │   │   ├── QrCodePane.java        二维码页
    │   │   │   ├── ImgMetaPane.java       图片信息页
    │   │   │   ├── StripMetaDialog.java   去除元信息对话框（策略 + 批量结果）
    │   │   │   ├── SqlPane.java           MyBatis SQL 页（上粘日志 / 下出结果）
    │   │   │   ├── SqlCodeArea.java       只读 SQL 结果框（行号 + 语法着色）
    │   │   │   ├── TextDiffPane.java      文本比对页
    │   │   │   ├── DiffView.java          左右分屏差异视图
    │   │   │   ├── ResultPanel.java       摘要结果展示组件
    │   │   │   ├── SettingsPane.java      设置页（卡片 + 开关）
    │   │   │   ├── ToggleSwitch.java      自绘开关控件
    │   │   │   ├── ThemeManager.java      主题装配与切换
    │   │   │   ├── Icons.java             线性图标路径集合
    │   │   │   └── UiKit.java             页面内复用构件
    │   │   └── util/
    │   │       ├── ByteSizes.java         字节数的人类可读表示
    │   │       ├── ClipboardUtil.java     剪贴板封装
    │   │       ├── PngEncoder.java        极简 PNG 编码器（二维码 / ICO 条目共用）
    │   │       ├── IcoEncoder.java        ICO 容器（6 字节头 + 16 字节/项目录 + PNG 数据）
    │   │       └── SystemTheme.java       系统明暗配色探测（结果缓存到 theme.cache）
    │   └── resources/
    │       ├── com/daliwan/tool/styles/
    │       │   ├── app.css                    结构样式（只引用语义颜色变量）
    │       │   ├── theme-dark.css             深色配色
    │       │   └── theme-light.css            浅色配色
    │       ├── icons/                         窗口/任务栏图标（build_icons.py 生成的多尺寸 PNG）
    │       └── （图标说明见下方「应用图标」）
    └── test/java/com/daliwan/tool/core/
        ├── DigestServiceTest.java
        ├── JsonFormatterTest.java
        ├── JsonTreeBuilderTest.java
        ├── JsonDocumentTest.java
        ├── JsonTableAutoTest.java
        ├── XlsxExporterTest.java
        ├── UnicodeCodecTest.java
        └── UrlCodecTest.java
```

`core` 包不引用任何 JavaFX 类型，因此全部逻辑都能用普通单元测试覆盖，界面层只负责取值、调用、展示。

**应用图标**：源图是 `tools/icon-source.png`（写实羊角锤产品图：铬钢锤头 + 木纹柄），`tools/build_icons.py` 把它合成为应用图标——泛洪抠除白底、高光滚降去贼光、加柔和投影、贴到液态蓝色圆角底上，输出 7 档 PNG 与多尺寸 ICO。产物同步到两处——`src/main/resources/icons/`（窗口图标，随 jar 打包）和 `src/windows/assets/icon.ico`（`jpackage --icon` 用，决定 exe 文件与任务栏图标）。改图标只需替换 `tools/icon-source.png` 再跑一遍 `python tools/build_icons.py build`，然后**重新打包**（应用内图标是从 resources 里读的）。找不到 `icon.ico` 时 jpackage 会退回默认图标而不是报错，所以换图后最好用 `python tools/check_exe_icon.py` 核一下。Windows 还有图标缓存，资源管理器仍显示旧图时重启 explorer 或把 exe 改个名即可。

---

## 实现要点

**1. 摘要为什么用 `MessageDigest` 而不是工具库**

JDK 内置实现跨平台一致，无需引入 Commons Codec 或 Hutool。文件计算采用 64KB 缓冲的 `digest.update()` 循环，避免整文件读入内存。

**2. 所谓「16 位 MD5」**

MD5 摘要固定 128 位（32 个十六进制字符），不存在 16 位算法。「16 位 MD5」是取 32 位结果的第 9 到第 24 个字符，属于展示惯例，安全性没有提升。SHA 系列不提供该形式。

**3. JSON 为什么不做「解析成对象树再序列化」**

`readTree` 后重新序列化会带来三个副作用：字段顺序可能变化、重复键被合并、数字经 double 往返后精度丢失。本项目改用 Jackson 流式 token API 逐个重排，只改动空白字符，语义与字面量全部保持原样。树视图同样基于流式递归，不依赖 databind。

**4. 行号与语法高亮为什么需要 RichTextFX**

JavaFX 原生 `TextArea` 是纯文本控件：既无法对局部文字着色，也没有行号栏的扩展点。本项目改用 RichTextFX 的 `CodeArea`——它按段落虚拟化渲染，支持用 `StyleSpans` 给不同区间挂样式类，并内置 `LineNumberFactory` 生成行号。

两个实现细节值得记录：

- RichTextFX 的着色落在 `Text` 节点上，CSS 必须用 `-fx-fill` 而非 `-fx-text-fill`；且选择器要带上容器类（`.json-code-area .json-key`），否则会被 `.text` 的基础色规则按权重覆盖。
- 高亮用正则逐 token 匹配并挂样式，键的正则必须排在普通字符串之前（用 `(?=\s*:)` 前瞻判定），否则带冒号的键会被当成字符串。

**5. 代码框的剪贴板为什么只走纯文本**

RichTextFX 的 `CodeArea` 复制时除了纯文本，还会往剪贴板塞一份自有的带样式数据；粘贴时先把它取出来强转成 `byte[]`。JavaFX 24 起剪贴板里的二进制数据改用 `ByteBuffer` 存放，这一句直接抛 `ClassCastException`，整个粘贴动作跟着没掉。

迷惑之处在于：从记事本、IDEA 这类只放纯文本的程序复制过来是好的（剪贴板里没有那个私有格式，走不到强转），唯独「在自己这个框里复制一行、再粘到下一行」怎么按 Ctrl+V 都没反应。项目里的 `ui/SafeCodeArea` 覆盖了 `copy` / `paste`，两个方向都只读写纯文本——JSON 与 SQL 本来就是纯文本，带样式跨程序复制没有意义；剪切走的是 `copy`，一并安全。

**6. 主题为什么拆成三个样式表**

JavaFX 没有 CSS 变量语法，但支持「被查找的颜色」：在 `.root` 上定义 `-c-text: #e7e9ef`，任何规则都能用 `-fx-background-color: -c-text` 引用。

据此把样式分成两层：`app.css` 只写结构与形态，颜色一律引用 `-c-*`；`theme-dark.css` / `theme-light.css` 各自给这批变量赋值。切换主题时 `Scene.getStylesheets()` 换一个文件即可，界面无需重建，页面代码里也不该出现写死的颜色。

两处踩过的坑：

- **自定义滚动条不生效**。Modena 默认规则是 `.scroll-bar:vertical > .thumb`，选择器权重高于只写 `.scroll-bar > .thumb`，必须补上方向伪类才能覆盖。
- **点过的按钮像仍被选中**。Modena 用 `-fx-focus-color` 给聚焦控件铺一层主色底，与「选中态」撞色。解决方式是把焦点色设为透明，聚焦反馈改由输入控件自己的 `:focused` 边框提供。

**6. 页面惰性构建**

17 个页面在首次选中时才创建并缓存，避免启动阶段同时初始化全部控件。

**7. 图标不引入图标字体**

导航与按钮图标是一组 16×16 网格上的 SVG 描边路径，集中在 `Icons.java` 里。颜色由 `-fx-stroke` 控制，因此能自动跟随主题、以及导航项的选中态；换成图标字体则要额外打包字体文件，且在深色主题下换色更麻烦。

**8. 系统配色怎么取**

优先走 JavaFX 25 的 `Platform.getPreferences()`：配色直接由工具包提供，系统切换明暗时 `colorSchemeProperty` 会实时回调，主题立即跟上，不再需要起任何外部进程。toolkit 没启动的场合（右键转 PDF 的独立短进程、单元测试）拿不到偏好，才退回带 1.5 秒超时的 `reg query` 读 `AppsUseLightTheme`（macOS 用 `defaults`）；任何环节失败都退回浅色，最坏结果只是没跟随系统。

启动时先用上次落盘的缓存配色渲染首帧，再让后台校准一次——「跟随系统」的探测现在零成本（不起进程），但校准仍放在后台线程，保持首帧不被任何事堵住。

**9. 窗口尺寸不写死**

`Screen.getPrimary().getVisualBounds()` 给出的是排除任务栏后的可用区域，且是逻辑像素（已含 DPI 缩放），可以直接当布局尺寸用。初始宽高取该区域的 62% × 78%，再限制到 880×600 ~ 1600×900 之间，并保证不超出可用区域；最小尺寸同样按屏幕收缩，否则小屏上用户没法把窗口再缩小。

**10. JSON 为什么合并成一页**

「JSON 格式化」与「JSON 树视图」两个入口功能高度重叠（都要贴一段 JSON、都要校验语法、都要拖文件），实际用起来还得在两项之间来回切，因此合并为一页、一块区域两种形态：

- 文本态：格式化 / 压缩直接原地替换框内文本，改坏了 `Ctrl + Z`；
- 树视图态：切过去即按当前文本解析，文本是唯一数据源，因此不存在两处内容不一致，也不用额外放一个「生成树」按钮。

树视图用 `ToggleGroup` 控制可见性，但切换会先尝试解析：内容为空或语法错误时停在文本视图并给出错误行列，不做「切过去看一个空树」这种无意义跳转。切换按钮还处理了 ToggleGroup 的一个坑——再次点击已选中的按钮会把选中态清空，需要在监听器里把旧选中项按回去。

**11. MyBatis 日志怎么还原成 SQL**

只按 `Preparing:` / `Parameters:` 两个标记定位，前面有什么都不影响解析——时间戳、级别、Spring Boot 的 `--- [nio-8080-exec-1]`、Logger 名都能正确跳过，其中 Logger 名还会留下来当「来源」显示。参数引号由日志里的类型决定：`01(String)` 必须是 `'01'`，若按数字处理会变成 `1`，语义就变了。`?` 的替换是逐字符扫描的，字符串字面量、反引号标识符与 `--` / `/* */` 注释里的问号一律不碰；`[11, 22](ArrayList)` 这类集合参数按元素展开，正好对上 `<foreach>` 生成的多个占位符。美化交给 sql-formatter 的 Java 移植版，它抛异常时退回未美化的拼接结果——宁可排版难看，也不能把 SQL 弄丢。着色则叠在美化之后：`SqlHighlighter` 逐字符扫一遍，把关键字、函数、字符串、数字、注释切成不重叠的区间，界面层按区间贴样式类——这一步不放在正则里，是因为 SQL 里的 `--` 可能出现在字符串中、引号也可能出现在注释里，正则一旦错位，后面整段颜色都会花。着色只影响显示，`复制 SQL` 拿到的仍是纯文本，粘到客户端里不带任何标记。

**12. 去除元信息为什么剪结构而不是重绘**

重绘（解码 → 重画 → 再编码）最省事，但 JPEG 重编码必然掉画质、体积还可能变大，对「只是不想让别人看到拍摄地点」这个诉求完全不成比例。JPEG / PNG / WebP / GIF 都是分块容器，元数据各自待在独立块里：JPEG 的 APP1（EXIF / XMP）、APP13（IPTC）、COM，PNG 的 `tEXt` / `zTXt` / `iTXt` / `eXIf` / `tIME`，WebP 的 `EXIF` / `XMP `，GIF 的注释扩展与 XMP 应用扩展。做法是逐块扫描、保留块原样搬运，只把带元数据的块摘掉——像素数据一个字节都不碰，PNG 的 CRC 也不用重算（每个块的 CRC 只校验自己）。

几处容易翻车的地方：

- **RIFF 的长度字段是小端**。WebP 删块后要重算 `RIFF` 头的总长度，同时清掉 `VP8X` 里「存在 EXIF / XMP」的两个标志位，否则解码器会按标志位去找已经不存在的块。
- **JPEG 的方向标记不能跟着一起删**。手机照片的像素是横着存的，靠 `Orientation` 转正，整段删掉照片就躺下了。所以默认重建一个 26 字节的最小 EXIF 段，只含这一个标签；不需要的可以选丢弃，或把旋转烘进像素（那就必须重编码）。
- **GIF 是链式结构**，必须顺着 `0x21` 扩展 / `0x2C` 图像 / `0x3B` 结束逐块走，不能按固定偏移跳——每帧都可能带自己的局部调色板。
- **ICC 与 EXIF 要区别对待**：ICC 只描述颜色如何解释，不含任何身份信息，删掉反而让广色域照片发灰，所以默认保留。

TIFF / BMP 的结构里没有独立的元数据块（TIFF 的元数据就是 IFD 本身），这时才退回重编码，并在结果里标记 `reencoded`、提示画质可能变化。输出统一先写同目录临时文件再整体替换，中途失败不会留下半截文件。

**13. Win11 为什么把菜单项藏进「显示更多选项」**

Win11 的新右键菜单换了一套扩展模型：只有实现了 `IExplorerCommand`、并在包清单里登记过 `desktop4:FileExplorerContextMenus` 的（带包标识的）程序，才能进第一层；传统 `shell\<verb>\command` 这种静态菜单项仍然被支持，但只出现在旧式完整菜单里。绿色版不打包 MSIX，也就没有包标识，于是只能落到「显示更多选项」。26H2 又加了一层：默认连这个入口都不显示，得先去「设置 → 个性化 → 右键菜单」把它打开，自定义项才找得回来。要在第一层显示，必须额外写一个 native 的 COM DLL 并做 sparse package（还要装证书），体积和风险都与这个工具的定位不相称。真正的零成本做法是让用户按 `Shift + 右键`——它会绕过新菜单直接弹旧菜单；想永久直接显示，就在设置里打开「Win11：换回经典右键菜单」。

那个开关改的是 `HKCU\Software\Classes\CLSID\{86ca1aa0-34aa-4e8b-a509-50c905bae2a2}\InprocServer32` 的默认值，把它写成空串：这个 CLSID 是外壳用来加载新菜单组件的，`InprocServer32` 为空就等于「别加载它」，外壳退回旧菜单。这是**绕过准入条件**，不是满足它——我们并没有变成新菜单认的那种扩展，只是把菜单换了个样式，所以代价得说清楚：一是它**改的是全局右键菜单外观**，所有文件、所有程序都会变成 Win10 样式，用户装的其他右键扩展也跟着换位置，因此默认关闭、勾选保存时再确认一次；二是外壳只在启动时读一次，所以必须重启 `explorer.exe`（连同已打开的文件夹窗口一起关掉）；三是这是社区做法而非微软公开设置，功能更新后可能失效，因此开关做成可逆的，删掉整棵键就回到 Win11 默认样式。启动时还会回读一次注册表来校准开关状态——配置里记的可能和实际不一致（比如用别的工具改过），界面不能撒谎。

**14. 表格导出为什么默认 xlsx、为什么用 fesod**

CSV 是文本格式，中文 Excel 打开会连踩三个坑：无 BOM 乱码（用 UTF-8 BOM 可以绕）、值里带逗号引号要按 RFC 4180 转义（多数工具转不干净）、以及**长数字变科学计数法**——`13812345678` 进去出来成了 `1.38123E+10`，订单号、身份证号全部报废。xlsx 里每个单元格自带类型，数字与文本各归各位，所以导出菜单把 Excel 放在第一位。写出用的是 Apache Fesod（原 FastExcel，`org.apache.fesod:fesod`，POI 社区原班人马孵化）：自带 SXSSF 式流式写出，5000 行导出不到一秒，也不必为一次导出背上 POI 全家桶。数字列的判定很保守——只把「纯数字、无前导 0、有效数字 15 位以内」的单元格转成数值，`007` 这类编号和超长数字一律留文本，宁可让它左对齐，也不能悄悄丢精度。表头不走 fesod 的默认样式（14 号加粗 + 25% 灰底，列一多就糊成一片），改成 11 号白底，靠加粗区分；列宽按表头和全部内容的最长者自动撑开（中文算两个字符宽），下限 8 个字符、上限 60 个字符——单元格里塞了整段 JSON 也不至于把表拉到几屏宽。列宽是在写出前一次性算好的，不用 `LongestMatchColumnWidthStyleStrategy` 那种「每个单元格回写一次列宽」的做法，实测 5 万行 × 15 列开着样式和裸写一样快（约 1.8 s，差异在噪声里）。

**15. PDF 转 Excel 为什么要先剥水印**

Stirling 的 `PdfToXlsx` 从文本层取字形、按坐标聚类成行列，这条路对干净文档是对的，但报价单、合同几乎都在背景上铺着「京东报价单」「内部资料 严禁外传」这类大字水印。水印字有文本层，字号大、铺满整页，于是每一个行列位置都被塞进一个单字，本来一行一条的数据被纵向撑成四五条，导出的 xlsx 满屏是「价 / 报 / 件 / 器」这种孤立字——用户看到的就是「转得太差」。

`PdfToXlsx` 的入口是整份文档，中间层 `PageData` 不对外暴露，没有插过滤钩子的地方。但 `PageReader`、`PageAnalyzer`、`SheetBuilder`、`XlsxWriter` 都是 public 的，所以 `XlsxRebuilder` 自己把它们串起来，在 `PageData` 上插一层 `WatermarkFilter`：剥完水印再交给同一套识别逻辑，表格算法一行没改，不会引入第二套规则。

判据不用绝对字号——同一份文档里正文字号千差万别，跨文档更不可比。用的是「同字号档内的字符重复度」：把全文按半磅归档，某一档至少 100 字、且去重字符数 / 总字符数低于 2%，就判为水印。实测那份报价单的水印档是 1749 个字符只由 7 个字构成（比率 0.004），而真数据档哪怕全是数字，比率也在 0.08 以上，中间隔着两个数量级。三重保护：被判水印的字符超过全文 60% 时认为「文档本身内容重复」整体放弃，单页剔完一个字不剩时保留原页，只按字号档整体剔除不做逐字判断。

流程上读三遍文件：第一遍只收集字形判水印（不解析图形，便宜），第二遍用干净字形重算文档级统计（正文字号、行距、页眉页脚），第三遍才带图形做逐页分析。三遍是为了让统计量不受水印污染——拿脏数据算出来的「正文字号」会把行距和字号判断一起带偏。

顺带把默认分表策略从「每页一张工作表」改成「整篇一张、跨页续表」：250 页的文档原来的默认行为是产出 266 个 sheet，每个只有二三十行，跨页的同一张表在下一页从 A1 重新开始。改的是 `XlsxRebuilder.Mode` 的默认值，`PAGE` / `TABLE` 两种模式保留着，只是界面上还没暴露开关。

**16. 折行合并为什么必须看 PDF 坐标**

剥掉水印之后还有一层脏：一个单元格里的长文字（需求描述、商品名称）在 PDF 上会折成两三行，而这几行之间往往没有横向表格线。表格检测按文字基线切行，于是一条记录变成好几行——首行有序号和编码，后面几行只有长文本那两列，导出的 xlsx 看上去就像「一条数据占了四五格」。

一开始想用「首列为空就并到上一行」，这是错的：序号列空着但有值的行也可能是真实记录（备注单独一行、分行录的明细）。所以 `TableRowMerger` 在**版面层**（`PageLayout`）动手，判据全部来自真实坐标，四条同时成立才合并：首列（表格最左的非空列）上一行有值、本行没有；本行顶边与上一行底边的间隙不超过上一行高度的 60%（紧贴着，而不是隔着段落间距）；本行至少一半的格子横向落在上一行某个格子里；两行都没有跨行单元格。

有框线的表格用更硬的判据：`FoundCell` 自带四条边的存在性，**上一行底下没有横线**就说明这两行在 PDF 里属于同一个格子。这条把另一种错行也覆盖了——单元格内容垂直居中时，文本列会落在一行、序号和金额落在下一行，两行的列完全错开、没有任何重叠，靠几何判据永远判不出来，但「中间没横线」是确凿的。

跨页的折行还要多接一次。表格检测是按页做的，下一页顶部那几行在内容上属于上一页最后一条记录，却被当成新行。`TableRowMerger.chain` 在写盘前把两页接上，条件是：上一页的表格贴到页面底部、本页的表格贴到页面顶部、本页首行首列为空且明显比整行窄。代价是写盘要**延后一页**——不看到下一页就不知道上一页最后一行该不该并。

实测那份京东报价单：88 行里有 45 行是满屏孤立字的水印行，剥完水印剩 88 行、其中 15 行是折行残留，合并后 70 行，45 条数据与合计金额完整。剩下的残余不是合并逻辑能解决的——引擎把表格里的半截文字当成了表格外的段落，那些字不在单元格里。

**17. 数字类型为什么要按列复核**

把数字认成真正的数值是好事（金额能直接求和），但 PDF 里的数字不都是数：版本号 `1.10` 数值化会变成 `1.1`，编码 `007` 会变成 `7`，长流水号会被 Excel 转成科学计数——这些改写一旦落盘就还原不了。

难点是 `1.10` 和 `16.00` 长得一模一样。`CellTyper` 的编码正则已经覆盖了前导零、多段点分、12 位以上长数字，漏的恰恰是「单段小数 + 末位零」。`TypedCellGuard` 用**列内小数位的一致性**补这一刀：金额列的小数位是固定的（整列两位），版本号列则长短不一（`1.0` / `1.1` / `1.10`）。所以只有当某个值的位数与它所在列的多数位数不一致、并且末位是 0（数值化一定丢字）时才退回文本。这样金额列的 `16.00` 留着可计算，版本号列的 `1.10` 变成文本 `1.10`。

判据要用整列信息，而 `WorkbookSink` 是一行一行往下吐的，所以 `GuardedSink` 先把一张表的 `Row` 缓存起来，`endSheet` 时按列统一修正再转发。缓存的是 `Row` 引用本身，没有复制数据；超过 5 万行就放弃修正直接透传——宁可保留上游的原始判断，也不能把内存吃光。

**18. 二维码识别为什么不能给 `Image` 传「目标尺寸」**

起因是一张 165×181 的发票截图识别不出来。排查后发现 ZXing 本身没问题：同一张图用 `ImageIO` 原样读取，默认的 `HybridBinarizer` 一次就读出 `01,32,,25332000000261528283,160000.00,20250620,,F07A`。问题出在界面加载那一层——`new Image(url, 2000, 2000, true, true, true)` 里 `requestedWidth/Height` 是**缩放目标而不是上限**：JavaFX 会把比它小的图也放大到 2000，于是 165×181 被拉成 1823×2000（11 倍），`smooth=true` 的双线性插值把二维码模块的边缘糊成灰边，局部自适应二值化直接失效。实测 1000px 能读、500px 又读不出，缩放比不同结果还飘。

修法是两层。第一层把加载改成 `new Image(url, 0, 0, true, false, true)` 原样加载，等比压缩只在 `QrCodeService` 里对**超过** 2000px 的大图做（只缩不放）。第二层给解码加兜底：绝大多数图走「原图 + HybridBinarizer」一次命中，失败才依次换 `GlobalHistogramBinarizer`、Otsu 硬二值化、小图最近邻放大、反色图，每种再试两种二值化器。之所以把全局直方图放在第二位，是因为实测那张 1823×2000 的糊图它一次就读出来了，而单纯放大、裁剪暗区、旋转全都救不回；反色图则补上了「浅色码深色底」这个 ZXing 默认必挂的场景。所有候选都惰性生成，正常图片零额外开销（14 个二维码测试合计 0.87 s）。

界面上还补了一处交互：识别成功后 `input.setText` 会触发 250ms 防抖重新生成二维码，而 `regenerate()` 会写「✓ 已生成…」把识别结果冲掉。现在状态栏延迟 320ms 再写回「✓ 已识别：内容预览（N 字符）」，用户不必去输入框里找识别出了什么。

识别入口也在这一轮补齐了：整页接 `UiKit.installFileDrop` 收拖进来的图片，再加 Ctrl+V。快捷键走 **场景级 event filter**（`VBox` 自己拿不到键盘焦点，焦点通常在 TextArea 或按钮上），并且焦点落在 `TextInputControl` 时放行——否则会把用户往输入框里粘贴文本的操作抢走。粘贴优先取剪贴板位图（截图工具复制过来的就是 Image），没有位图再退回图片文件。按钮、拖拽、粘贴三个入口最终都汇到同一个 `decodeAsync`，不重复实现解码。

**19. PDF 转长图为什么要流式写 PNG**

「所有页拼成一张长图」看着只是 `drawImage` 叠一叠，第一版也确实是这么写的：先开一张总宽 × 总高的 `BufferedImage`，逐页画上去，再转 `int[]` 交给 PNG 编码器。结果一测就翻车——A4 一页 150 DPI 是 218 万像素，票据类页面（2370×1580 pt）一页就上千万像素，几十页叠起来就是几亿像素：整图画布、`int[]`、`PngEncoder` 的原始扫描行三份同时在内存里，几百兆到上 GB，40 兆像素的「预算」只够十几页就报「页数过多」。

真正的解法是不把整张图放进内存。`PngEncoder` 加了一条流式通道：调用方按 y 逐行回调提供像素，编码器每行即时做「过滤字节 + RGBA」→ 喂给 `Deflater`，压缩出的字节凑够 1MB 就作为一个 `IDAT` 块直接写盘（PNG 允许把 zlib 流拆成多个 IDAT，解码器会拼起来）。这样内存只有「一页 BufferedImage + 一行 + 一块压缩缓冲」，与总页数无关。`convertLong` 据此改成游标式：按 y 找到所属页，只有换页时才渲染下一页并缓存，取该页对应的行按最大宽度居中填进去。

内存不再是瓶颈后，反而要防「图太高打不开」——几十万像素高的 PNG，浏览器和照片查看器大多直接失败。所以按「单张总高度 60000 像素」分段：**页数多就切成多张长图**（`-长图-1.png`、`-2.png`…），而不是降分辨率或报错；只有单页本身就超过 60000 时才降 DPI（最低 40）。实测 250 页 A4 切成 6 张 993×59010、约 20 秒出图，30 页 A2 一段写成 1208×51210，ImageIO 都能正常读回。

**20. 图片压缩为什么按「透明与否」分两路**

「压缩」对不透明照片就是把 JPEG 质量从 1.0 降到 0.82 重编码，体积通常腰斩；但带透明通道的图不能这么干——JPEG 没有 alpha，透明区会变成黑块或白块。所以先扫一遍 alpha：真有半透明像素就仍输出 PNG（保住透明，代价是 PNG 本身压不动多少，只能靠把超过 4096 的边缩下来减体积），全不透明（哪怕 PNG 带 alpha 通道但值都是 255）就转 JPEG 换更高压缩率。

**长图不能按最长边缩**：一张 992×23851 的文档长图，若按「最长边 4096」缩会把宽度一起压成 170 像素、糊成一条什么也看不出。所以纵横比超过 3:1 的长条图（长图 / 全景 / 长截图）一律不缩尺寸、只做质量压缩（992×23851 保持原样，3.4MB→2.3MB）；另外 JPEG 宽高上限是 65535，超了退回 PNG。

**白底文档 / 截图走索引色（有彩色）或二值化（无彩色）**：报告、合同、聊天记录这类长图几乎都是白底黑字（实测一份渗透测试报告长图彩色像素只占 0.18%）。对纯黑白图，JPEG 既压不狠又会在文字边缘留下抖动，改成 Otsu 阈值二值化成 1 位黑白 PNG 反而又小又清晰——3.4 MB 降到 264 KB（−92%）。

但真实文档很少是纯黑白：检验报告有红章、封面有彩色 logo、正文有蓝色签名。早先按「彩色 < 3%」判文档，一份彩色占 2.98% 的报告刚好被判成照片、走 JPEG 0.82，4.65 MB 只压到 2.6 MB，文字还是糊的。现在把判据改成只看白底（> 50% 即视为文档），彩色多少只决定「怎么编码」：

- 彩色 < 0.5% → 二值化 1 位 PNG；
- 其余 → **索引色 PNG**（8 位下标 + PLTE），先量化到 32~256 色再逐行写盘。

索引色的收益来自「同色字节连片」：白底量化后是成片的同一个下标，deflate 能压到真彩图的三分之一，而文字边缘一个像素都不会被 JPEG 的 DCT 抹糊。同一份报告 4.65 MB → 1.20 MB（−74%），比原来 2.6 MB 的 JPEG 更小也更清楚。

**量化为什么要自己写**：`ImageQuantizer` 用 5-5-5 直方图做中位切分（32768 个桶），并额外做三件事，缺一件结果就不对：

1. **固定 8 级灰阶**放在调色板最前面，中性像素（RGB 三通道差 ≤ 22）直接按亮度落档，不进最近色搜索——不加这条，文字抗锯齿那几百种「近似灰白」会各占一个下标，索引图行内几乎没有重复，体积反而比 JPEG 大；
2. **黑白不受量化**：接近纯白 / 纯黑的像素直接映射到白、黑两项，否则白底会被平均成浅灰，整页发灰；
3. **彩色 6 倍加权**，且彩色够多（≥ 2%）时把中性色整桶排除出切分——红章、蓝 logo 面积往往不到 1%，按像素数切分根本分不到名额（实测蓝 logo 直接被压成黑块）。

还有一个坑：切不动的盒子（整块颜色落在同一个直方图桶里，比如纯色圆章）不能靠「把像素数改小」标记为不可切，那会把它的 RGB 均值弄脏，最后得到一个诡异的颜色。`split` 里改用冻结集合，盒子切不动就只标记为不可再选。

**档位**是给用户的取舍开关：高质量 256 色 / JPEG 0.92、标准 64 色 / 0.82、小体积 32 色 / 0.62（照片长边同时压到 2560）。档位存在 `settings.properties` 里由程序现读，而不是写进注册表的命令行——右键菜单那条命令是安装时写死的，为了换档去重写注册表不值得。

还有个坑是压完反而更大：已经 0.3 质量的 120×120 小图，重编码到 0.82 只会更胖。这时候直接删掉刚生成的文件、标「已跳过」，不给用户凭空多一个更大的垃圾。手机照片还要注意 EXIF 方向——重编码会丢掉整段 EXIF，先把方向烘进像素（复用 `ImageOrientation`），否则竖拍照片会横躺。

## 已知限制

- MD5 与 SHA-1 均已被证明存在碰撞攻击，仅适用于完整性校验、缓存键等非安全场景。**不要用于密码存储或数字签名**——密码场景应使用 BCrypt、Argon2 或 PBKDF2。
- Base64 与 URL 页面面向文本，不含二进制文件编解码。
- 对称加密的明文按 UTF-8 处理，解密非文本（二进制）数据时结果会显示为乱码。
- RSA 使用 PKCS#1 v1.5 填充，未实现 OAEP；新系统建议自行改用 OAEP 以获得更好的安全性。
- OCR 用**内置的 RapidOCR**（PP-OCRv4 + ONNX Runtime，模型与动态库随程序分发，用户不需要另装任何东西）。两个使用上的约束：一是首次识别要把约 28 MB 模型解压到系统临时目录，比后续慢几百毫秒（进页面时会后台预热，把这段等待挪到看图的时候）；二是 RapidOCR 一个 JVM 进程内只允许一种引擎与模型，首次调用后即固定，所以固定用 V4、不提供运行时切换。另外它的字典以中英文为主，日文 / 韩文等只能识别其中的汉字与拉丁部分。
- Office ⇄ PDF 走**内嵌的 Stirling Office Convert**（MIT）：`stirling-office-convert-topdf` 管 Office → PDF，同项目的 `stirling-office-convert`（core）管 PDF → Office（DOCX / XLSX / PPTX / TXT），两者共用 PDFBox + POI，无水印、无评估弹窗、无授权文件。它按 Java 25 编译，整个项目的 `maven.compiler.release` 也跟着提到 25，打包脚本会优先找 JDK 25 并喂给 Maven。联动注意：Stirling 0.2.2 要求 PDFBox 3.0.8（它调用了 `TrueTypeFont.setEnableGsub`，3.0.2 上直接 `NoSuchMethodError`），pom 里 PDFBox 版本必须跟随。引擎不支持 WPS 私有格式，`.wps` 已从可转换列表移除。PDF 拆分合并与图片转 PDF 不依赖外部程序。
- **AVIF 解码靠原生库，且要替上游擦一次屁股**：JDK 的 ImageIO 不认 AVIF（AV1 编码，纯 Java 没有可用解码器），只有 `avif-imageio-native-reader`（libavif + libdav1d 的 JNI 包装，LGPL-3.0，原生库本身 BSD）能用——注意它把 libavif 的**本地库按平台**放在 `META-INF/native/<arch>/`，四个平台 17 MB，本产品只有 Windows 版，shade 时用 filter 只留 `amd64/*.dll`。更麻烦的是 0.1.0 对**带 alpha 的图**有 bug：解出来的四通道整体错开一位（读到的是 `A,R,G,B`），不透明的图正常；`AvifConverter.restoreAlphaChannels` 按这个固定错位转回来，上游发新版后删掉即可。这类「包装层有 bug」没法靠换 API 绕过（reader 只有这一条路径），只能测出来再兜。
- **SVG → ICO 只加了一个 780 KB 的库，容器与编码全是自己写的**：纯 Java 的 SVG 渲染器里 Batik 最全，但会拖进整个 XMLGraphics 家族与 XML 解析器（十几 MB），对卡着 100 MB 分发红线的绿色版不划算；选 jsvg 2.2.0（MIT、零传递依赖、静态 user agent）。选它之前用探针实测过一个关键点：`SVGDocument.render(null, g, new ViewBox(0,0,size,size))` 会把 SVG 按自身 `preserveAspectRatio` 默认值（`xMidYMid meet`）**等比缩放并居中**，非正方形图标四周自动留透明边——所以不需要自己算 fit 矩形，也就不存在拉扁的风险。ICO 容器只有「6 字节头 + 每项 16 字节目录」，图像数据从 Vista 起允许直接塞 PNG，复用现成的 `PngEncoder` 一百行就够，比引 imageio-ico 插件干净；宽高是 `BYTE`，256 按规范写 0。安全上用 `ResourcePolicy.DENY_EXTERNAL`（允许文档内 `#id` 与内嵌 `data:`，拒绝绝对 URL / 任意文件路径），配合 jsvg 默认不展开 XML 实体、不支持脚本。代价是 jsvg 不支持 `foreignObject` / 脚本 / `font-face`，复杂设计稿可能缺元素，且 PNG 条目的 ICO 在 XP 上不认。
- JSON 树视图节点上限 20 万个；超过 3000 个节点时「展开全部」只展开三层。
- 去除元信息对 JPEG / PNG / WebP / GIF 是无损剪裁，对 BMP / TIFF 退回重编码（画质与体积都可能变化）；HEIC / RAW 等需要专门解码器的格式暂不支持，会明确提示先转成 JPEG 或 PNG。结构异常、剪不动的文件同样走重编码兜底，不会把原图改坏。
- **拖放全程不碰 `getDragboard()`，只在放下那一刻读一次文件列表**：`hasFiles()` 看着像读个布尔值，实际要穿过 JNI 调 Windows 的 `IDataObject::EnumFormatEtc`——拖拽源程序（资源管理器、浏览器、聊天工具）得把数据对象上挂的每一种格式都准备好才能枚举完，拖图片时还会临时拉起缩略图 / 属性处理器这类 Shell 扩展，一次几百毫秒到几秒不等，且**同步阻塞在界面线程上**。`DRAG_OVER` 每秒几十次、`DRAG_ENTERED` 还会随指针穿过子节点反复触发，只要在其中任何一个里问一句 `hasFiles()`，界面就一卡一卡甚至彻底冻住——表现就是「文件刚进窗口就死了」。所有页面统一走 `UiKit.installFileDrop()`：悬停阶段只 `acceptTransferModes`（不跨进程），内容是不是文件等 `DRAG_DROPPED` 再看，不是文件就 `setDropCompleted(false)`。另外高亮状态用场景坐标判断是否真的离开投放区，避免在子节点之间移动时样式反复重算。每次拖拽结束会在 `~/.daliwan/dnd.log` 追加一行：**界面最大间隔**是相邻两次 `DRAG_OVER` 的最大间隔，直接反映界面线程被堵了多久（正常个位数毫秒），排障时先看它。
- **Office ⇄ PDF 只挂在右键菜单上，不在侧栏占位**：转一份文档是「一次性、就地完成」的动作，原本那两个页面做的事（拖入 → 排队 → 逐个转 → 回显状态）在资源管理器里点两下就能完成，而且用户本来就在文件所在的目录里，不必再打开工具箱走一遍选文件。于是侧栏的「Office 转 PDF」「PDF 转 Office」两页连同公共骨架 `BatchConvertPane` 一起删掉了，能力全部落在右键菜单：命令行开关 → `core/cli` 下的命令类 → 转完弹结果卡片，界面只负责进度和结果，不承载入口。判断标准是「这个动作是否需要用户待在程序里反复调参」——需要（JSON、比对、加密）就留页面，不需要（转换一份文件）就只留右键。
- 输入触发的文本比对还带一个自增 token，输入继续变化时旧结果直接丢弃。
  文本比对另有规模上限（参与比较 6000 行、编辑距离 1500）：Myers 每轮都要留一份
  `int[2*max+1]` 的快照，6000 行差异悬殊的文本能吃到近 300MB，超出上限就退化为
  「整段替换」展示。二维码识别对超过 2000px 的图片只缩小、不放大，避免上百 MB 的照片完整解码。
- **输出文件命名统一走 `FileNames.uniqueTarget`**：各页面自己写时容易踩同一个坑——
  用 `toLowerCase().endsWith(".pdf")` 判断后缀（大小写不敏感）却用 `replace(".pdf", ...)`
  拼接（大小写敏感），用户输入「报告.PDF」时算出来的目标路径永远相同，`Files.exists`
  恒为真，界面线程直接死循环。
- **OCR 引擎单例 + 推理串行**：RapidOCR 的 native 推理上下文不是线程安全的，
  `OcrService` 里所有 `runOcr` 用同一把锁串行，引擎实例懒加载一次后复用；
  加载失败抛的是 `UnsatisfiedLinkError` 这类 `Throwable`，统一包成 `OcrException`
  并提示装 Visual C++ 运行库，界面上给的是原因而不是一串堆栈。
- 未做代码签名，Windows 首次运行如出现 SmartScreen 提示属正常现象。

---

### 打包产物怎么验证

直接双击 `dist\daliwan_tool\大力丸.exe` 走一遍常用功能即可；源码级验证跑 `mvn test`（core 层全部逻辑）。
