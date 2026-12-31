$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location -LiteralPath $root

try {
    $driverJar = Join-Path $root 'target\dependency\postgresql-42.7.4.jar'
    if (-not (Test-Path -LiteralPath $driverJar -PathType Leaf)) {
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $driverJar) | Out-Null
        Invoke-WebRequest `
            -Uri 'https://repo.maven.apache.org/maven2/org/postgresql/postgresql/42.7.4/postgresql-42.7.4.jar' `
            -OutFile $driverJar `
            -UseBasicParsing
    }

    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [System.IO.Compression.ZipFile]::OpenRead($driverJar)
    try {
        if (-not ($archive.Entries.FullName -contains 'org/postgresql/Driver.class')) {
            throw 'The PostgreSQL JDBC driver JAR is invalid or missing its driver class.'
        }
    } finally {
        $archive.Dispose()
    }

    & (Join-Path $root 'compile.bat')
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }

    $pointer = [IntPtr]::Zero
    try {
        if (-not [string]::IsNullOrWhiteSpace($env:DATABASE_URL)) {
            $databaseUrl = $env:DATABASE_URL
            Write-Host '[CampusFind] Using inherited DATABASE_URL (credentials not displayed).'
        } else {
            $secureUrl = Read-Host 'Enter the Neon connection URL (input is hidden)' -AsSecureString
            if ($secureUrl.Length -eq 0) {
                throw 'DATABASE_URL is empty; migration stopped before reading local records.'
            }
            $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureUrl)
            $databaseUrl = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
        }

        if ([string]::IsNullOrWhiteSpace($databaseUrl)) {
            throw 'DATABASE_URL is empty; migration stopped before reading local records.'
        }

        $env:DATABASE_URL = $databaseUrl
        $env:APP_ENV = 'prod'
        Write-Host '[CampusFind] DATABASE_URL is ready for the connectivity check (credentials not displayed).'

        & java -cp 'out;target\dependency\postgresql-42.7.4.jar' com.campusfind.Main --migrate-data
        exit $LASTEXITCODE
    } finally {
        if ($pointer -ne [IntPtr]::Zero) {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
        }
        Remove-Item Env:DATABASE_URL -ErrorAction SilentlyContinue
        Remove-Item Env:APP_ENV -ErrorAction SilentlyContinue
    }
} catch {
    Write-Error $_.Exception.Message
    exit 1
}
