# Read-only fallback for hotel lounges and other categories; never log request URLs.
$ErrorActionPreference = 'Stop'
$entry = Get-Content -LiteralPath "$PSScriptRoot/../.env" | Where-Object { $_ -match '^\s*SBIZ_API_KEY\s*=' } | Select-Object -First 1
if (-not $entry) { throw 'SBIZ_API_KEY missing' }
$secret = ($entry -split '=',2)[1].Trim().Trim('"').Trim("'")
$encoded = [uri]::EscapeDataString([uri]::UnescapeDataString($secret))
$matchesFound = @()
foreach ($district in @('28185','28177')) {
 $page = 1
 do {
  $url = 'https://apis.data.go.kr/B553077/api/open/sdsc2/storeListInDong?divId=signguCd&key=' + $district + '&numOfRows=1000&pageNo=' + $page + '&type=json&serviceKey=' + $encoded
  try { $r = Invoke-RestMethod -Uri $url -TimeoutSec 30 } catch { throw ('Request failed for ' + $district + ' page ' + $page + ': ' + $_.Exception.GetType().Name) }
  if ($r.header.resultCode -ne '00') { throw ('API result not successful for ' + $district) }
  $matchesFound += @($r.body.items | Where-Object { $_.rdnmAdr -match '인하로91번길 4$|인천타워대로 251$' -or $_.bizesNm -match '홀리데이|스트리트91|street91|카페더스토리' })
  Write-Output ('District ' + $district + ' page ' + $page + ' total=' + $r.body.totalCount)
  $page++
 } while (($page - 1) * 1000 -lt [int]$r.body.totalCount -and $page -le 60)
}
$matchesFound | ConvertTo-Json -Depth 8 | Set-Content -Encoding utf8 "$PSScriptRoot/../.tmp/sbiz-unmatched-addresses.json"
$matchesFound | Select-Object bizesId,bizesNm,brchNm,indsSclsNm,rdnmAdr,flrNo,lat,lon | ConvertTo-Json -Depth 4
