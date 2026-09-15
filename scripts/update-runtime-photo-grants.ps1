# 기존 런타임 계정에 사진 접수·승인에 필요한 권한을 부여한다. 비밀번호를 출력하지 않는다.
$ErrorActionPreference='Stop'
$dbName=(Get-Content (Join-Path $PSScriptRoot '../.env') | Where-Object { $_ -match '^MYSQL_DATABASE=' } | Select-Object -First 1).Split('=',2)[1].Trim()
if($dbName -notmatch '^[A-Za-z0-9_]+$'){throw 'Invalid database'}
"GRANT SELECT, INSERT ON ${dbName}.place_submission_photo TO 'midpoint_app'@'%'; GRANT INSERT, UPDATE ON ${dbName}.place_identity TO 'midpoint_app'@'%'; GRANT INSERT, UPDATE ON ${dbName}.curated_place TO 'midpoint_app'@'%';" | docker exec -i midpoint-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --batch'
if($LASTEXITCODE -ne 0){throw 'Grant failed'}
