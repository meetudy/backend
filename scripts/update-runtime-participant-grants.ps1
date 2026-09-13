# 기존 런타임 계정에 참가자 추가·삭제용 INSERT/DELETE를 부여한다. 계정을 새로 만들지 않는다.
$ErrorActionPreference = 'Stop'
$dbName = $null
foreach ($line in Get-Content -LiteralPath (Join-Path $PSScriptRoot '../.env')) {
    if ($line -match '^\s*MYSQL_DATABASE\s*=(.*)$') {
        $dbName = $matches[1].Trim().Trim('"').Trim("'")
    }
}
if ($dbName -notmatch '^[A-Za-z0-9_]+$') { throw 'Explicit MYSQL_DATABASE is required' }
"GRANT INSERT, DELETE ON ${dbName}.participant TO 'midpoint_app'@'%';" |
    docker exec -i midpoint-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --batch'
if ($LASTEXITCODE -ne 0) { throw 'Participant runtime permission update failed' }
