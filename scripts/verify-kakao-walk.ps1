#requires -Version 7.0
# 역할: 시드 역 중심점에서 실시간 카페 후보까지 소수 도보 요청을 검증한다.
# 키와 외부 장소/경로 원문은 저장하지 않으며, 재실행마다 API 쿼터를 사용한다.
$ErrorActionPreference = 'Stop'
$keyLine = Get-Content (Join-Path $PSScriptRoot '../.env') | Where-Object { $_ -match '^\s*KAKAO_API_KEY\s*=' } | Select-Object -First 1
if (-not $keyLine) { throw 'KAKAO_API_KEY missing' }
$apiKey = ($keyLine -split '=',2)[1].Trim().Trim('"').Trim("'")
$headers = @{ Authorization = 'KakaoAK ' + $apiKey }
$seed = Get-Content (Join-Path $PSScriptRoot '../src/main/resources/db/migration/V1__init_subway.sql') -Raw -Encoding utf8
function Distance($lat1, $lon1, $lat2, $lon2) {
    $dy = ($lat2-$lat1)*111195
    $dx = ($lon2-$lon1)*111195*[Math]::Cos($lat1*[Math]::PI/180)
    [Math]::Round([Math]::Sqrt($dx*$dx+$dy*$dy),1)
}
try {
    foreach ($station in @('왕십리','강남','성수','잠실')) {
        # 이 네 역에는 동명 별개 역이 없다. 해당 시드 노드의 평균을 코드와 같은 7자리로 계산한다.
        $pattern = "\(\d+, '" + $station + "', '[^']+', (?:'[^']*'|NULL), (?:'[^']*'|NULL), ([\d.]+), ([\d.]+), TRUE\)"
        $nodes = [regex]::Matches($seed,$pattern)
        if ($nodes.Count -eq 0) { throw 'Station seed not found' }
        $lat = [Math]::Round(($nodes | ForEach-Object { [decimal]$_.Groups[1].Value } | Measure-Object -Average).Average,7)
        $lon = [Math]::Round(($nodes | ForEach-Object { [decimal]$_.Groups[2].Value } | Measure-Object -Average).Average,7)
        $places = Invoke-RestMethod -Uri "https://dapi.kakao.com/v2/local/search/category.json?category_group_code=CE7&x=$lon&y=$lat&radius=800&sort=distance&size=15" -Headers $headers -TimeoutSec 20
        # 역 바로 위 카페를 피하기 위해 반환된 15개 중 가장 먼 후보 한 곳을 선택한다.
        $place = $places.documents | Select-Object -Last 1
        if (-not $place) { throw 'No cafe candidate' }
        foreach ($mode in @('BROAD_FIRST','SHORTEST')) {
            $response = Invoke-RestMethod -Uri "https://dapi.kakao.com/v2/routing/walk?start_x=$lon&start_y=$lat&end_x=$($place.x)&end_y=$($place.y)&route_mode=$mode" -Headers $headers -TimeoutSec 20
            $steps = @($response.route.legs | ForEach-Object { $_.steps })
            $first = $steps | Select-Object -First 1
            $points = 0
            foreach ($step in $steps) { $points += @($step.path.points).Count }
            [pscustomobject]@{
                station=$station; nodes=$nodes.Count; latitude=$lat; longitude=$lon; mode=$mode
                status=$response.status; meters=$response.route.properties.totalDistance; seconds=$response.route.properties.totalTime
                straightMeters=(Distance $lat $lon ([double]$place.y) ([double]$place.x))
                startOffsetMeters=$(if ($first) { Distance $lat $lon $first.properties.y $first.properties.x } else { $null })
                exitSteps=@($steps | Where-Object { $_.properties.guidance -match '출구' }).Count
                indoorSteps=@($steps | Where-Object { $_.properties.guidance -match '역사 내' }).Count
                pathPoints=$points
            } | ConvertTo-Json -Compress
        }
        $places=$null; $place=$null; $response=$null; $steps=$null
    }
} catch {
    if ($_.Exception.Response) { Write-Output ('HTTP_STATUS='+[int]$_.Exception.Response.StatusCode) }
    else { Write-Output ('ERROR_TYPE='+$_.Exception.GetType().Name) }
    exit 1
} finally { $apiKey=$null; $keyLine=$null; $headers=$null }
