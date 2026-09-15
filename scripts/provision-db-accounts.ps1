# Local Docker DB account split. Credentials are written only to ignored files, never output.
# Existing volumes/data are preserved. Existing account names cause an abort, not a password reset.
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$envValues = @{}
foreach($line in Get-Content .env) { if($line -match '^\s*([^#=\s]+)\s*=(.*)$') { $envValues[$matches[1]]=$matches[2].Trim().Trim('"').Trim("'") } }
if(Test-Path .env.db-admin){throw 'Already provisioned or partial run: inspect existing local secret files first'}
$db=$envValues['MYSQL_DATABASE']; if(!$db){$db='midpoint'}
if($db -notmatch '^[A-Za-z0-9_]+$'){throw 'Invalid DB name'}
if(!$envValues['MYSQL_PORT']){$envValues['MYSQL_PORT']='3307'}
$oldUser=$envValues['MYSQL_USER']; if($oldUser -notmatch '^[A-Za-z0-9_]+$'){throw 'Invalid previous user'}
$appPass=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$migrationPass=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$utf8=[Text.UTF8Encoding]::new($false)
# Save recoverable secrets before account creation; never print SQL containing passwords.
[IO.File]::WriteAllText((Join-Path (Get-Location) '.env.db-admin'), "MYSQL_DATABASE=$db`nMYSQL_ROOT_PASSWORD=$($envValues['MYSQL_ROOT_PASSWORD'])`nLEGACY_DB_USER=$oldUser`n",$utf8)
[IO.File]::WriteAllText((Join-Path (Get-Location) '.env.migration'), "MYSQL_HOST=localhost`nMYSQL_PORT=$($envValues['MYSQL_PORT'])`nMYSQL_DATABASE=$db`nMIGRATION_DB_USER=midpoint_migrator`nMIGRATION_DB_PASSWORD=$migrationPass`n",$utf8)
$sql=@"
CREATE USER 'midpoint_app'@'%' IDENTIFIED BY '$appPass';
CREATE USER 'midpoint_migrator'@'%' IDENTIFIED BY '$migrationPass';
GRANT SELECT ON ${db}.* TO 'midpoint_app'@'%';
GRANT INSERT, UPDATE, DELETE ON ${db}.room TO 'midpoint_app'@'%';
GRANT INSERT, DELETE ON ${db}.participant TO 'midpoint_app'@'%';
GRANT INSERT, UPDATE ON ${db}.place_submission TO 'midpoint_app'@'%';
GRANT INSERT, UPDATE, DELETE ON ${db}.curated_place_station TO 'midpoint_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES, CREATE TEMPORARY TABLES ON ${db}.* TO 'midpoint_migrator'@'%';
"@
$result = $sql | docker exec -i midpoint-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot' 2>&1
if($LASTEXITCODE -ne 0){throw 'Provision failed. Secret files retained for recovery; SQL output suppressed.'}
$lines=@(Get-Content .env | Where-Object { $_ -notmatch '^\s*(MYSQL_ROOT_PASSWORD|MYSQL_USER|MYSQL_PASSWORD)\s*=' })
$lines+=@('MYSQL_USER=midpoint_app',"MYSQL_PASSWORD=$appPass")
[IO.File]::WriteAllText((Join-Path (Get-Location) '.env'),($lines -join "`n")+"`n",$utf8)
Write-Output 'Provisioned runtime and migration accounts. Legacy privileges retained until verification.'
# V11 적용 뒤 scripts/update-runtime-review-grants.ps1을 실행해 보조 테이블 권한도 추가한다.
# V14 적용 뒤 scripts/update-runtime-photo-grants.ps1을 실행해 사진·승인 권한을 추가한다.

