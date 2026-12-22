$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Push-Location $repoRoot
try {
    $envPath = Join-Path $repoRoot '.env'
    if (-not (Test-Path -LiteralPath $envPath)) {
        throw '.env is missing. Copy .env.example to .env first.'
    }
    & git check-ignore --quiet .env
    if ($LASTEXITCODE -ne 0) {
        throw '.env is not ignored by Git. Refusing to write local credentials.'
    }

    $lines = [System.IO.File]::ReadAllLines($envPath)
    $values = @{}
    foreach ($line in $lines) {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
            $key = $Matches[1]
            $value = $Matches[2]
            if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
                $value = $value.Substring(1, $value.Length - 2)
            }
            $values[$key] = $value
        }
    }

    foreach ($required in @('POSTGRES_DB', 'POSTGRES_USER', 'POSTGRES_PASSWORD')) {
        if ([string]::IsNullOrWhiteSpace($values[$required])) {
            throw "Required .env value is missing: $required"
        }
    }

    if ($values['POSTGRES_USER'] -in @('nexofinanti_app', 'nexofinanti_migrator')) {
        throw 'POSTGRES_USER must remain a separate local bootstrap administrator.'
    }
    $hostPort = [string]$values['POSTGRES_HOST_PORT']
    if ([string]::IsNullOrWhiteSpace($hostPort)) { $hostPort = [string]$env:POSTGRES_HOST_PORT }
    $databaseUrl = [string]$values['DB_URL']
    $localUrlPattern = '^(jdbc:postgresql://(?:localhost|127\.0\.0\.1):)(?<port>\d+)/(?<database>[^/?]+)(?<suffix>\?.*)?$'
    $databaseUrlMatch = $null
    if (-not [string]::IsNullOrWhiteSpace($databaseUrl)) {
        $databaseUrlMatch = [regex]::Match($databaseUrl, $localUrlPattern)
        if (-not $databaseUrlMatch.Success) {
            throw 'DB_URL must point to localhost or 127.0.0.1 for this local-only bootstrap helper.'
        }
        if ($databaseUrlMatch.Groups['database'].Value -ne [string]$values['POSTGRES_DB']) {
            throw 'DB_URL database name must match POSTGRES_DB. No local database changes were made.'
        }
        if ([string]::IsNullOrWhiteSpace($hostPort)) {
            $hostPort = $databaseUrlMatch.Groups['port'].Value
        }
    }
    if ([string]::IsNullOrWhiteSpace($hostPort)) { $hostPort = '5432' }
    if ($hostPort -notmatch '^\d{1,5}$' -or [int]$hostPort -lt 1 -or [int]$hostPort -gt 65535) {
        throw 'POSTGRES_HOST_PORT must be a valid TCP port.'
    }
    if ([string]::IsNullOrWhiteSpace($databaseUrl)) {
        $databaseUrl = "jdbc:postgresql://localhost:$hostPort/$($values['POSTGRES_DB'])"
    }
    else {
        $databaseUrl = $databaseUrlMatch.Groups[1].Value + $hostPort + '/' + [string]$values['POSTGRES_DB'] + $databaseUrlMatch.Groups['suffix'].Value
    }

    if ($values['DB_USERNAME'] -and $values['DB_USERNAME'] -ne 'nexofinanti_app') {
        Write-Host 'Switching DB_USERNAME to the restricted runtime role.'
    }

    function New-LocalSecret {
        $bytes = New-Object byte[] 32
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $rng.GetBytes($bytes)
            return ([BitConverter]::ToString($bytes).Replace('-', '').ToLowerInvariant())
        }
        finally {
            $rng.Dispose()
        }
    }

    $runtimePassword = [string]$values['DB_PASSWORD']
    if ($runtimePassword.Length -lt 48 -or
        $runtimePassword -match '^(replace-with|change-me|your-)' -or
        $runtimePassword -eq [string]$values['POSTGRES_PASSWORD']) {
        $runtimePassword = New-LocalSecret
    }

    $migrationPassword = [string]$values['DB_MIGRATION_PASSWORD']
    if ($migrationPassword.Length -lt 48 -or
        $migrationPassword -match '^(replace-with|change-me|your-)' -or
        $migrationPassword -eq [string]$values['POSTGRES_PASSWORD'] -or
        $migrationPassword -eq $runtimePassword) {
        $migrationPassword = New-LocalSecret
    }

    $updates = @{
        POSTGRES_HOST_PORT = $hostPort
        DB_URL = $databaseUrl
        DB_USERNAME = 'nexofinanti_app'
        DB_PASSWORD = $runtimePassword
        DB_MIGRATION_USERNAME = 'nexofinanti_migrator'
        DB_MIGRATION_PASSWORD = $migrationPassword
    }

    $seen = @{}
    $newLines = New-Object System.Collections.Generic.List[string]
    foreach ($line in $lines) {
        if ($line -match '^\s*(POSTGRES_HOST_PORT|DB_URL|DB_USERNAME|DB_PASSWORD|DB_MIGRATION_USERNAME|DB_MIGRATION_PASSWORD)\s*=') {
            $key = $Matches[1]
            if ($seen.ContainsKey($key)) {
                throw "Duplicate .env key found: $key. Resolve duplicates manually; no credentials were written."
            }
            $seen[$key] = $true
            $newLines.Add("$key=$($updates[$key])")
        }
        else {
            $newLines.Add($line)
        }
    }
    foreach ($key in @('POSTGRES_HOST_PORT', 'DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD')) {
        if (-not $seen.ContainsKey($key)) { $newLines.Add("$key=$($updates[$key])") }
    }

    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllLines($envPath, $newLines.ToArray(), $encoding)

    $composeArgs = @('--env-file', '.env', '-f', 'infra/local/compose.yaml')
    & docker compose @composeArgs up -d postgres
    if ($LASTEXITCODE -ne 0) { throw 'Unable to start the local PostgreSQL service.' }

    $postgresReady = $false
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        & docker compose @composeArgs exec -T postgres pg_isready -U $values['POSTGRES_USER'] -d $values['POSTGRES_DB'] *> $null
        if ($LASTEXITCODE -eq 0) {
            $postgresReady = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if (-not $postgresReady) { throw 'Local PostgreSQL did not become ready. No database role changes were attempted.' }

    $containerSqlPath = '/tmp/nexofinanti-bootstrap-runtime-roles.sql'
    & docker compose @composeArgs cp 'infra/local/bootstrap-runtime-roles.sql' "postgres:$containerSqlPath"
    if ($LASTEXITCODE -ne 0) { throw 'Unable to copy the role bootstrap SQL into the PostgreSQL container.' }

    $processEnvironmentKeys = @(
        'DB_USERNAME', 'DB_PASSWORD', 'DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD'
    )
    $previousProcessEnvironment = @{}
    foreach ($key in $processEnvironmentKeys) {
        $previousProcessEnvironment[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        [Environment]::SetEnvironmentVariable($key, [string]$updates[$key], 'Process')
    }
    try {
        & docker compose @composeArgs exec -T `
            -e DB_USERNAME -e DB_PASSWORD -e DB_MIGRATION_USERNAME -e DB_MIGRATION_PASSWORD `
            postgres sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" exec psql --no-psqlrc --set ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" --file /tmp/nexofinanti-bootstrap-runtime-roles.sql'
        if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL role bootstrap failed. Review the error above; no database objects were dropped.' }
    }
    finally {
        foreach ($key in $processEnvironmentKeys) {
            [Environment]::SetEnvironmentVariable($key, $previousProcessEnvironment[$key], 'Process')
        }
        & docker compose @composeArgs exec -T --user root postgres rm -f $containerSqlPath *> $null
    }

    Write-Host 'PostgreSQL runtime and migration roles are configured.'
    Write-Host 'Local secrets were saved only in the Git-ignored .env file; values were not printed.'
    Write-Host 'Next: run .\infra\local\load-backend-env.ps1, then run mvnw.cmd verify from backend before starting Spring Boot.'
}
finally {
    Pop-Location
}