$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$backendPath = Join-Path $repoRoot 'backend'
$envPath = Join-Path $repoRoot '.env'
if (-not (Test-Path -LiteralPath $envPath)) {
    throw '.env is missing. Run bootstrap-runtime-roles.ps1 first.'
}

$allowed = @('DB_URL', 'DB_MIGRATION_USERNAME', 'DB_MIGRATION_PASSWORD')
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

foreach ($required in $allowed) {
    if ([string]::IsNullOrWhiteSpace($values[$required])) {
        throw "Required .env value is missing: $required"
    }
}

$previousEnvironment = @{}
foreach ($key in $allowed) {
    $previousEnvironment[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
}

$locationPushed = $false
try {
    foreach ($key in $allowed) {
        Set-Item -Path "Env:$key" -Value $values[$key]
    }

    Push-Location $backendPath
    $locationPushed = $true
    $classpathFile = Join-Path (Get-Location) 'target\flyway-classpath.txt'

    & .\mvnw.cmd -q dependency:build-classpath "-Dmdep.outputFile=$classpathFile" '-DincludeScope=runtime'
    if ($LASTEXITCODE -ne 0) {
        throw 'Failed to build Flyway runtime classpath.'
    }

    $dependencies = (Get-Content -Raw -LiteralPath $classpathFile).Trim()
    $classesPath = Join-Path (Get-Location) 'target\classes'
    $resourcesPath = Join-Path (Get-Location) 'src\main\resources'
    $classpath = "$classesPath;$resourcesPath;$dependencies"

    $migrationCode = @'
import org.flywaydb.core.Flyway;

try {
    Flyway.configure()
        .dataSource(
            System.getenv("DB_URL"),
            System.getenv("DB_MIGRATION_USERNAME"),
            System.getenv("DB_MIGRATION_PASSWORD"))
        .locations("classpath:db/migration")
        .defaultSchema("public")
        .load()
        .migrate();

    System.out.println("FLYWAY_MIGRATE_COMPLETED");
} catch (Exception exception) {
    exception.printStackTrace();
    System.exit(1);
}

/exit
'@

    $migrationCode | & jshell --class-path $classpath --feedback concise
    if ($LASTEXITCODE -ne 0) {
        throw 'Flyway migration failed. The backend must not be started.'
    }
}
finally {
    if ($locationPushed) {
        Pop-Location
    }
    foreach ($key in $allowed) {
        if ($null -eq $previousEnvironment[$key]) {
            Remove-Item -Path "Env:$key" -ErrorAction SilentlyContinue
        } else {
            Set-Item -Path "Env:$key" -Value $previousEnvironment[$key]
        }
    }
}
