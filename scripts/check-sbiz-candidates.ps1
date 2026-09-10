# Read-only public-data probe. Never print the API key or request URL; no DB writes.
$ErrorActionPreference = 'Stop'
$entry = Get-Content -LiteralPath "$PSScriptRoot/../.env" | Where-Object { $_ -match '^\s*SBIZ_API_KEY\s*=' } | Select-Object -First 1
if (-not $entry) { throw 'SBIZ_API_KEY missing' }
$secret = ($entry -split '=',2)[1].Trim().Trim('"').Trim("'")
$encoded = [uri]::EscapeDataString([uri]::UnescapeDataString($secret))
$rows = @()
foreach ($district in @('28185','28177','41117','41550','41450','41150')) {
  $page = 1
  do {
    $url = 'https://apis.data.go.kr/B553077/api/open/sdsc2/storeListInDong?divId=signguCd&key=' + $district + '&indsSclsCd=I21201&numOfRows=1000&pageNo=' + $page + '&type=json&serviceKey=' + $encoded
    try { $r = Invoke-RestMethod -Uri $url -TimeoutSec 30 } catch { throw ('Request failed for district ' + $district + ': ' + $_.Exception.GetType().Name) }
    if ($r.header.resultCode -ne '00') { throw ('API result not successful for ' + $district) }
    $rows += @($r.body.items)
    Write-Output ('District ' + $district + ' page ' + $page + ' count=' + @($r.body.items).Count + ' total=' + $r.body.totalCount)
    $page++
  } while (($page - 1) * 1000 -lt [int]$r.body.totalCount -and $page -le 5)
}
$outDir = Join-Path $PSScriptRoot '../.tmp'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$rows | ConvertTo-Json -Depth 8 | Set-Content -Encoding utf8 (Join-Path $outDir 'sbiz-district-cafes.json')
$rows | Where-Object { $_.bizesNm -match '노벰버|november|델로|플로르|오브제|쿠아모스|스트리트|STREET|홀리데이|더라운지' -or $_.rdnmAdr -match '인하로91번길 4$|비룡5길 18$|인계로 254$|시민로121번길 8$|컨벤시아대로230번길 42$|인천타워대로 251$|송도과학로16번길 13-25$|미사강변중앙로 164$|미사강변한강로 420$' } | Select-Object bizesId,bizesNm,brchNm,rdnmAdr,flrNo,hoNo,lat,lon | ConvertTo-Json -Depth 4
