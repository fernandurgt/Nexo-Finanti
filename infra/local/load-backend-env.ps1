$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$envPath = Join-Path $repoRoot '.env'
if (-not (Test-Path -LiteralPath $envPath)) {
    throw '.env is missing. Copy .env.example to .env and run bootstrap-runtime-roles.ps1 first.'
}

$allowed = @(
    'DB_URL',
    'DB_USERNAME',
    'DB_PASSWORD',
    'DB_MIGRATION_USERNAME',
    'DB_MIGRATION_PASSWORD',
    'OIDC_ISSUER_URI',
    'OIDC_AUDIENCE',
    'OIDC_ALLOWED_CLIENT_ID'
)
$values = @{}
foreach ($line in [System.IO.File]::ReadAllLines($envPath)) {
    if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
        $key = $Matches[1]
        if ($allowed -contains $key) {
            $value = $Matches[2]
            if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
                $value = $value.Substring(1, $value.Length - 2)
            }
            $values[$key] = $value
        }
    }
}

foreach ($required in @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD')) {
    if ([string]::IsNullOrWhiteSpace($values[$required])) {
        throw "Required .env value is missing: $required"
    }
}

foreach ($key in @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD')) {
    Set-Item -Path "Env:$key" -Value $values[$key]
}
$oidcLoaded = 0
foreach ($key in @('OIDC_ISSUER_URI', 'OIDC_AUDIENCE', 'OIDC_ALLOWED_CLIENT_ID')) {
    if (-not [string]::IsNullOrWhiteSpace($values[$key]) -and $values[$key] -notmatch 'your-oidc|replace-with|example\.') {
        Set-Item -Path "Env:$key" -Value $values[$key]
        $oidcLoaded++
    }
}
Write-Host 'Database configuration loaded into this PowerShell process. Secret values were not printed.'
if ($oidcLoaded -ne 3) {
    Write-Warning 'One or more OIDC settings were not loaded from .env. Set valid OIDC environment variables before starting the API.'
}