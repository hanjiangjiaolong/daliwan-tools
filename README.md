# 大力丸（DaLiWan）

一个**本地运行**的桌面工具箱：哈希摘要、JSON 处理、MyBatis 日志还原 SQL、编码转换、对称/非对称加密、二维码、文本比对、图片元数据与 OCR、Office / 图片 / CSV / AVIF / SVG / PDF 之间的格式互转（27 种源扩展名），以及 Windows 更新开关。首次启动自动开始 30 天试用，到期凭机器码激活；不联网、不上传任何内容、不依赖第三方服务。

**Apache-2.0** 开源 ｜ JavaFX 25 界面 ｜ 构建与运行需 **JDK 25** ｜ 绿色版自带运行时，目标机器不用装 Java

源码仓库：<https://gitee.com/hanjiangjiaolong/daliwan-tools>

深色主题：

![哈希摘要](docs/screenshot-hash.png)

浅色主题：

![浅色主题](docs/screenshot-light.png)

---

## 下载与运行

**绿色版（推荐）**：解压 `release/daliwan_tool-windows-x64.zip`，双击 `大力丸.exe` 即可；整个目录拷到 U 盘也能跑。

**从源码跑**：

```bash
mvn javafx:run                  # 开发模式
java -jar target/daliwan_tool.jar
```

需要 JDK 25 与 Maven 3.9+（Office 转换引擎按 Java 25 编译）。

**打包**：`build-jpackage.bat`（加 `nopause` 参数可无人值守），产物在 `dist/daliwan_tool/` 与 `release/`。

### 试用与激活

首次启动自动开始 **30 天免费试用**，试用期内功能不受限制；剩余天数、到期日和机器码都在「关于 ▸ 授权管理」里。试用到期后，主界面和右键转换都会先弹授权窗，输入注册码才能继续。

- 注册码与当前机器的**设备指纹**绑定：`MachineGuid`（安装系统时生成）+ 系统盘卷序列号，合成 32 位机器码。
- 注册码 = 机器码的**双重 MD5**（第一遍小写、第二遍大写），按 `XXXX-XXXX-XXXX-XXXX` 输入。一台机器一个码，换机后需要重新签发。
- 全程离线校验，不联网、不上传机器信息；授权状态保存在 `~/.daliwan/license.properties`。
- 查看机器码：`大力丸.exe --license-status`；激活：`大力丸.exe --license-activate "XXXX-XXXX-XXXX-XXXX"`。这两个命令在试用结束后仍可用。
- 维护者签发注册码：`tools/license-code.bat "机器码"`。

> 试用记录跟着用户目录走，删除 `~/.daliwan/license.properties` 会重新计时；现有校验和只防手工改日期和回拨时钟，不防有意清目录。

---

## 功能一览

左侧导航 17 个页面，按使用频率分组排序；不用的页面可在设置里隐藏——**隐藏不等于删除**，它们会收进侧栏底部的「更多（N）」，随时还能选回来。文档转换里的 Office ⇄ PDF 不放页面，直接在资源管理器右键里用（见下文「资源管理器右键菜单」）。

| 分组 | 页面 | 干什么 |
| --- | --- | --- |
| JSON | JSON 工具 | 格式化 · 压缩 · 树视图 · 数组转表格 · 查找（Ctrl+F）· 还原 \u 转义 · 导出 xlsx |
| SQL | MyBatis SQL | 把 `Preparing` / `Parameters` 日志还原成可执行 SQL |
| 转换 | 时间戳 | 时间与时间戳互转 |
| 转换 | Base64 | 文本 / 图片 ⇄ Base64 · Data URI |
| 转换 | URL 编解码 | 百分号编码与还原 |
| 转换 | Unicode | `\uXXXX` 转义与还原 |
| 生成 | UUID · 随机串 | 批量生成标识与口令 |
| 工具 | 二维码 | 生成 · 识别 |
| 工具 | 文本比对 | 左右分屏 · 行内高亮（Myers 差分） |
| 工具 | 图片信息 | EXIF 查看 · 去除元信息 |
| 工具 | 图片压缩 | 文档 / 截图压成索引色 PNG（文字更锐利）、照片转 JPEG，三档强度可选，可挂右键 |
| 工具 | OCR 识别 | 图片文字提取（内置 RapidOCR） |
| 摘要 | 哈希摘要 | MD5 · SHA-1/256/384/512，支持大文件 |
| 加密 | 对称加密 | AES · DES · 3DES |
| 加密 | RSA | 密钥生成 · 加解密 · 签名验签 |
| 文档 | PDF 拆分合并 | 按页码范围拆分（`1-3,5,7-9`）或多份合并 |
| 文档 | 图片转 PDF | 多图合成一份 PDF，每图一页，可挂右键 |
| 系统 | Windows 更新 | 阻止 / 恢复 Windows 自动更新 |

完整的逐项清单、技术选型、已知限制与后续建议见 [docs/FEATURES.md](docs/FEATURES.md)；**所有支持的文件级与页面内转换**见下文「支持的格式转换（全表）」。

---

## 资源管理器右键菜单

设置页「系统集成」里五个独立开关，都只写当前用户注册表（HKCU），**不需要管理员权限**。

| 开关 | 出现在哪些文件上 | 右键里长什么样 | 结果 |
| --- | --- | --- | --- |
| 转 PDF | 15 种 Office 后缀（`.csv` 除外，归 CSV 组）+ `.png` `.jpg` `.jpeg` `.bmp` `.gif` `.tif` `.tiff` | Office 上是「大力丸 · 转 PDF」；图片上收成「大力丸 ▸」子菜单，含「图片转 PDF / 压缩图片」 | 源文件旁生成同名 PDF；图片多选时合成一份 `图片合集.pdf`，按选择顺序一页一张 |
| PDF 工具 | `.pdf` | 「大力丸 ▸」展开出 7 项 | 转 Word / 转 Excel（自动滤掉报价单式的背景水印，折行并回一条记录，版本号不被数值化，整篇一张表、跨页续表）/ 转 PPT / 提取文本 / 转图片（一页一张 PNG：单页放同目录，多页收进同名文件夹）/ 转长图（所有页纵向拼成 PNG，页数多时自动分成多张）/ 压缩 PDF（只重压内嵌图片，文字仍可选中；只设权限密码的会去掉加密后输出） |
| AVIF 转图片 | `.avif` | 「大力丸 ▸」展开出 2 项 | 转 JPG / 转 PNG（同目录同名，JPG 透明区域铺白底，PNG 保留透明） |
| CSV 转换 | `.csv` | 「大力丸 ▸」展开出 2 项 | 转 Excel（自动认 UTF-8 / GBK 编码，长编号不被科学计数法吃掉）/ 转 PDF（表头灰底加粗、自动列宽、折行、分页重复表头） |
| SVG 转 ICO | `.svg` `.svgz` | 「大力丸 · 转 ICO」（平铺一项） | 生成一份含 16 / 24 / 32 / 48 / 64 / 128 / 256 七档尺寸的 Windows 图标，非正方形 SVG 等比居中留透明边，不拉扁 |

结果都写在源文件所在目录，同名自动加序号，绝不覆盖。程序目录搬家后启动时会按当前路径重写注册表。

> 单个动作平铺、多个动作才收成子菜单——所以 Office、图片与 SVG 上是平铺一项，PDF、AVIF 与 CSV 上才是二级菜单。

---

## 支持的格式转换（全表）

上一节按**开关**分组（讲注册表落在哪），这一节按**源 → 产出**列全，照着找一行就行。

文件级转换：**8 类源格式 / 27 种扩展名 / 17 个动作 / 8 种产出**（`PDF` `DOCX` `XLSX` `PPTX` `TXT` `PNG` `JPG` `ICO`），全部离线完成，不用装 Office。

| 源格式 | → 产出 | 入口 |
| --- | --- | --- |
| Word 系 `.doc` `.docx` `.rtf` `.odt` | PDF | 右键「大力丸 · 转 PDF」 |
| Excel 系 `.xls` `.xlsx` `.xlsm` `.xlsb` `.ods` | PDF | 同上 |
| PPT 系 `.ppt` `.pptx` `.pptm` `.pps` `.ppsx` `.odp` | PDF | 同上 |
| 图片 `.png` `.jpg` `.jpeg` `.bmp` `.gif` `.tif` `.tiff` | PDF（单张同名；多选合成 `图片合集.pdf`） | 右键「大力丸 ▸ 图片转 PDF」 |
| 图片 `.png` `.jpg` `.jpeg` `.bmp` `.tif` `.tiff` | 压缩后的 JPG / PNG（文档量化成索引色、照片转 JPEG，超大先缩到 4096；强度在设置页选） | 右键「大力丸 ▸ 压缩图片」 |
| `.pdf` | Word `.docx` | 右键「大力丸 ▸ 转 Word」 |
| `.pdf` | Excel `.xlsx`（自动滤掉背景水印、合并折行、版本号保留原样，整篇一张表、跨页续表） | 右键「大力丸 ▸ 转 Excel」 |
| `.pdf` | PPT `.pptx` | 右键「大力丸 ▸ 转 PPT」 |
| `.pdf` | 纯文本 `.txt` | 右键「大力丸 ▸ 提取文本」 |
| `.pdf` | PNG（一页一张） | 右键「大力丸 ▸ 转图片」 |
| `.pdf` | PNG（所有页纵向拼成一张；页数多时自动分多张） | 右键「大力丸 ▸ 转长图」 |
| `.pdf` | 更小的 PDF（重压内嵌图片，文字与矢量内容不动；压不动会跳过） | 右键「大力丸 ▸ 压缩 PDF」 |
| `.avif` | JPG（透明铺白底） | 右键「大力丸 ▸ 转 JPG」 |
| `.avif` | PNG（保留透明） | 右键「大力丸 ▸ 转 PNG」 |
| `.csv` | Excel `.xlsx`（自动认 UTF-8 / GBK） | 右键「大力丸 ▸ 转 Excel」 |
| `.csv` | PDF（自绘表格） | 右键「大力丸 ▸ 转 PDF」 |
| `.svg` `.svgz` | ICO（内含 16 ~ 256 七档尺寸，等比居中、透明边） | 右键「大力丸 · 转 ICO」 |

页面内转换（不落文件，或只存结果）：

| 页面 | 转换 |
| --- | --- |
| 时间戳 | 日期时间 ⇄ Unix 时间戳（秒 / 毫秒） |
| Base64 | 文本 ⇄ Base64；图片 ⇄ Base64 / Data URI（解码后可另存原格式） |
| URL 编解码 | 原文 ⇄ 百分号编码（RFC 3986 / 表单） |
| Unicode | 字符 ⇄ `\uXXXX` |
| JSON 工具 | JSON ⇄ 格式化 / 压缩 / 树视图 / 表格视图；JSON 数组 → `.xlsx` |
| 二维码 | 文本 / URL → PNG 二维码；二维码图片 → 文本（支持拖拽、Ctrl+V 粘贴；截图、放大糊掉的图、反色码都能读，结果直接显示在状态栏） |
| 图片信息 | 图片（JPG / PNG / GIF / WebP / BMP / TIFF）→ 去掉元信息的同格式图片（像素不动）；HEIC / ICO / PSD 只读查看 |
| OCR 识别 | 图片 → 文本 |
| PDF 拆分合并 | PDF → 按页范围拆成多个；多个 PDF → 合并成一个 |
| 图片转 PDF | 多张图片 → 一份 PDF（每图一页） |
| 图片压缩 | 单张图片 → 更小的 JPG / PNG（压不动会跳过，不留更大的文件） |

同一份清单的逐项说明（含编码探测、分页规则、保真度边界）在 [docs/FEATURES.md](docs/FEATURES.md) 第二章。

命令行等价写法见同一章；路径带空格时用双引号包住，例如 `大力丸.exe --csv-to-pdf "D:\报表\9 月.csv"`。

---

## 常用设置

- **主题**：默认跟随系统深浅色，标题栏可一键切成固定深色或浅色
- **窗口记忆**：退出时记住窗口大小与最大化状态，下次启动原样还原；换了更小的屏幕会自动收进屏幕内
- **导航**：设置页可隐藏不用的页面，隐藏项收在侧栏底部「更多（N）」
- **Windows 更新**：阻止 / 恢复系统自动更新，按钮会弹 UAC；命令行等价写法 `--update-block on|off|status`
- **还原默认值**：设置页一键把所有开关拨回初始状态
- **授权管理**：关于 ▸ 授权管理，查看试用剩余天数、到期日与机器码，输入注册码后即时生效；试用到期后启动和右键转换都会先要求激活
- **配置位置**：`~/.daliwan/settings.properties`；授权状态在同目录的 `license.properties`
- **关于**：标题栏右上角的 ⓘ，显示版本、运行时、协议与第三方组件

---

## 测试与文档

```bash
mvn test        # 560 个单元测试，core 层不引用 JavaFX，可脱离界面跑
```

| 文档 | 内容 |
| --- | --- |
| [docs/FEATURES.md](docs/FEATURES.md) | 功能逐项清单、技术选型、已知限制、后续建议 |
| [docs/DESIGN.md](docs/DESIGN.md) | 目录结构、实现要点与已知限制的细节 |

---

## 开源协议

**Apache License 2.0**，全文见 [LICENSE](LICENSE)。

- 第三方组件的许可与归属见 [NOTICE](NOTICE)；主力组件是 Stirling Office Convert（MIT）、Apache PDFBox / POI / Fesod / Jackson（Apache-2.0）、ZXing（Apache-2.0）、RichTextFX（BSD-2-Clause）、JavaFX（GPL-2.0 with Classpath Exception）
- 打包产物用 jlink 附带一份精简 OpenJDK 运行时（GPL-2.0 with Classpath Exception），目标机器无需另行安装 Java
- 仓库里没有任何商业授权组件

> 授权与许可是两件事：源码仍按 Apache-2.0 授权；「30 天试用 + 机器码注册」只作用于官方发布的二进制包，是对官方发行版的使用便利安排，不构成对源码许可的额外限制。
