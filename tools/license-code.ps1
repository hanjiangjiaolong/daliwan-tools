param(
    [Parameter(Mandatory = $true, Position = 0)]
    [string]$MachineCode
)

# 离线生成注册码：机器码 -> md5(md5(机器码))
# 必须与 Java 端 LicenseCode.forMachine 完全一致：
#   1. 兼容带连字符/空格的输入，转大写，必须是 32 位十六进制
#   2. 第一遍 MD5 取小写十六进制
#   3. 第二遍 MD5 取大写十六进制
# 用法：tools\license-code.bat F52F9E2B1670724A7E7E00FF6B9D7006

$ErrorActionPreference = 'Stop'

$cleaned = $MachineCode -replace '[-－\s]', ''
if ($cleaned -notmatch '^[0-9A-Fa-f]{32}$') {
    Write-Host "机器码格式不对：应为 32 位十六进制。" -ForegroundColor Red
    Write-Host "例如：0123456789ABCDEF0123456789ABCDEF"
    exit 1
}

$normalized = $cleaned.ToUpperInvariant()

function Get-Md5Hex([string]$Text) {
    $algorithm = [System.Security.Cryptography.MD5]::Create()
    try {
        $bytes = [System.Text.Encoding]::ASCII.GetBytes($Text)
        $digest = $algorithm.ComputeHash($bytes)
        return (($digest | ForEach-Object { $_.ToString('x2') }) -join '')
    } finally {
        $algorithm.Dispose()
    }
}

$first = Get-Md5Hex $normalized
$code = (Get-Md5Hex $first).ToUpperInvariant()

Write-Host "机器码：$normalized"
Write-Host "注册码：$code" -ForegroundColor Green
Write-Host "（把注册码发给用户，在「授权」窗口里输入即可）"
