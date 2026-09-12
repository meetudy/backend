# V11 적용 후 기존 API 계정에 심사·자동 조회에 필요한 DML만 부여한다. 계정/비밀번호를 생성·변경하지 않는다.
$ErrorActionPreference = 'Stop'
$config = @{}
foreach ($line in Get-Content -LiteralPath (Join-Path $PSScriptRoot '../.env')) {
    if ($line -match '^\s*(MYSQL_DATABASE|MYSQL_USER)\s*=(.*)$') {
        $config[$matches[1]] = $matches[2].Trim().Trim('"').Trim("'")
    }
}
$dbName = $config['MYSQL_DATABASE']
$runtimeUser = $config['MYSQL_USER']
if ($dbName -notmatch '^[A-Za-z0-9_]+$' -or $runtimeUser -ne 'midpoint_app') {
    throw 'Expected explicit database name and midpoint_app runtime account'
}
$query = @"
GRANT INSERT, UPDATE ON ${dbName}.place_submission TO 'midpoint_app'@'%';
GRANT INSERT, UPDATE ON ${dbName}.place_submission_lookup TO 'midpoint_app'@'%';
SHOW GRANTS FOR 'midpoint_app'@'%';
"@
$query | docker exec -i midpoint-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --batch'
if ($LASTEXITCODE -ne 0) { throw 'Runtime grant update failed; apply V11 and verify the existing account first' }
