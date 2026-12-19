param(
    [string]$HostName = "127.0.0.1",
    [int]$Port = 6379,
    [int]$Requests = 10000,
    [int]$Clients = 50,
    [string]$DockerContainer = "shop-nosql-redis"
)

$ErrorActionPreference = "Stop"
$cli = Get-Command redis-cli -ErrorAction SilentlyContinue
$bench = Get-Command redis-benchmark -ErrorAction SilentlyContinue
$docker = Get-Command docker -ErrorAction SilentlyContinue
$dockerPath = 'C:\Users\ADMIN\AppData\Local\Programs\DockerDesktop\resources\bin\docker.exe'
if (-not $docker -and (Test-Path $dockerPath)) { $docker = Get-Item $dockerPath }
$dockerExe = if ($docker) { if ($docker.Source) { $docker.Source } else { $docker.FullName } }
$useDocker = (-not $cli -or -not $bench) -and $docker
if ((-not $cli -or -not $bench) -and -not $docker) { throw "Cần redis-cli và redis-benchmark trong PATH hoặc Docker Desktop đang chạy." }

function Invoke-RedisCli([string[]]$Command) {
    if ($script:useDocker) { & $script:dockerExe exec $script:DockerContainer redis-cli @Command }
    else { & $script:cli.Source -h $script:HostName -p "$script:Port" @Command }
}

function Invoke-RedisBenchmark([string[]]$Arguments) {
    if ($script:useDocker) { & $script:dockerExe exec $script:DockerContainer redis-benchmark @Arguments }
    else { & $script:bench.Source -h $script:HostName -p "$script:Port" @Arguments }
}

$ping = (Invoke-RedisCli @("PING") | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or "$ping" -ne "PONG") { throw "Redis không phản hồi PING tại ${HostName}:$Port" }

$prefix = "nosql:test:$([guid]::NewGuid().ToString('N'))"
$key = "${prefix}:string"
$zset = "${prefix}:views"
$list = "${prefix}:recent"
$checks = [System.Collections.Generic.List[object]]::new()

function Assert-Redis([string]$Name, [string[]]$Command, [string]$Expected) {
    $actual = ((Invoke-RedisCli $Command | Out-String).Trim() -replace '\s+', ' ')
    $expectedNormalized = $Expected -replace '\s+', ' '
    if ($LASTEXITCODE -ne 0 -or $actual -ne $expectedNormalized) {
        throw "$Name thất bại: mong đợi '$expectedNormalized', nhận '$actual'"
    }
    $script:checks.Add([pscustomobject]@{ KiemTra = $Name; KetQua = "PASS"; GiaTri = $actual })
}

try {
    # Data correctness and TTL (verify positive, bounded remaining TTL).
    Assert-Redis "String SET/GET" @("SET", $key, "Khang-Redis-Test", "EX", "60") "OK"
    Assert-Redis "Đọc lại giá trị" @("GET", $key) "Khang-Redis-Test"
    $ttlText = (Invoke-RedisCli @("TTL", $key) | Out-String).Trim()
    $ttl = [int]$ttlText
    if ($ttl -lt 1 -or $ttl -gt 60) { throw "TTL sai: $ttlText (cần 1..60 giây)" }
    $checks.Add([pscustomobject]@{ KiemTra = "TTL key"; KetQua = "PASS"; GiaTri = "$ttl giây" })

    # Sorted Set increments and ordering used by the product-view leaderboard.
    Invoke-RedisCli @("ZINCRBY", $zset, "1", "SKU_A") | Out-Null
    Invoke-RedisCli @("ZINCRBY", $zset, "2", "SKU_A") | Out-Null
    Invoke-RedisCli @("ZINCRBY", $zset, "5", "SKU_B") | Out-Null
    Assert-Redis "Điểm SKU_A" @("ZSCORE", $zset, "SKU_A") "3"
    Assert-Redis "Top Sorted Set" @("ZREVRANGE", $zset, "0", "0") "SKU_B"

    # List ordering, trim, and expiry match recently viewed implementation.
    Invoke-RedisCli @("LPUSH", $list, "SKU_A", "SKU_B", "SKU_C") | Out-Null
    Invoke-RedisCli @("LTRIM", $list, "0", "1") | Out-Null
    Assert-Redis "Giới hạn lịch sử xem" @("LRANGE", $list, "0", "-1") "SKU_C`nSKU_B"
    Invoke-RedisCli @("EXPIRE", $list, "604800") | Out-Null
    $listTtl = [int]((Invoke-RedisCli @("TTL", $list) | Out-String).Trim())
    if ($listTtl -lt 1 -or $listTtl -gt 604800) { throw "TTL lịch sử xem sai: $listTtl" }
    $checks.Add([pscustomobject]@{ KiemTra = "TTL lịch sử xem"; KetQua = "PASS"; GiaTri = "$listTtl giây" })

    "=== KIỂM THỬ TÍNH ĐÚNG ĐẮN (redis-cli) ==="
    $checks | Format-Table -AutoSize | Out-String | Write-Output
    "=== KIỂM THỬ HIỆU NĂNG (redis-benchmark) ==="
    "Máy chủ: ${HostName}:$Port | Requests: $Requests | Clients đồng thời: $Clients"
    Invoke-RedisBenchmark @("-h", "127.0.0.1", "-p", "6379", "-n", "$Requests", "-c", "$Clients", "-t", "set,get", "-q")
    if ($LASTEXITCODE -ne 0) { throw "redis-benchmark kết thúc với mã lỗi $LASTEXITCODE" }
}
finally {
    Invoke-RedisCli @("DEL", $key, $zset, $list) | Out-Null
}
