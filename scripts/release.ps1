[CmdletBinding()]
param([switch]$InitializeOnly)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$signing = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'PulseCity\signing'
$keystore = Join-Path $signing 'release.keystore'
$encryptedPassword = Join-Path $signing 'release-password.dpapi'
$alias = 'pulse-city-release'

$jdk = $env:JAVA_HOME
if (-not $jdk) {
    $androidStudioJbr = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path -LiteralPath (Join-Path $androidStudioJbr 'bin\keytool.exe')) {
        $jdk = $androidStudioJbr
    } else {
        $jdk = Split-Path -Parent (Split-Path -Parent (Get-Command keytool.exe).Source)
    }
}
$keytool = Join-Path $jdk 'bin\keytool.exe'

$directory = New-Item -ItemType Directory -Path $signing -Force
if ($directory.Attributes -band [IO.FileAttributes]::ReparsePoint) {
    throw 'Release signing requires a real local directory.'
}
$owner = [Security.Principal.WindowsIdentity]::GetCurrent().User
$acl = Get-Acl -LiteralPath $signing
$rules = $acl.GetAccessRules($true, $true, [Security.Principal.SecurityIdentifier])
$private = $acl.AreAccessRulesProtected -and $rules.Count -eq 1 -and
    $rules[0].IdentityReference -eq $owner -and $rules[0].AccessControlType -eq 'Allow' -and
    $rules[0].FileSystemRights -eq 'FullControl' -and $rules[0].InheritanceFlags -eq 'ContainerInherit, ObjectInherit'
if (-not $private) {
    $restricted = [Security.AccessControl.DirectorySecurity]::new()
    $restricted.SetAccessRuleProtection($true, $false)
    $restricted.SetAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
        $owner, 'FullControl', 'ContainerInherit, ObjectInherit', 'None', 'Allow'
    ))
    Set-Acl -LiteralPath $signing -AclObject $restricted
}

# Serialize first-time generation so two builds cannot create different signing keys.
$lock = [IO.File]::Open((Join-Path $signing 'release.lock'), 'OpenOrCreate', 'Write', 'None')
$temporaryEnvironment = @(
    'JAVA_HOME', 'ANDROID_HOME', 'PULSE_SIGNING_KEYSTORE', 'PULSE_SIGNING_STORE_PASSWORD',
    'PULSE_SIGNING_ALIAS', 'PULSE_SIGNING_KEY_PASSWORD'
)
$previousEnvironment = @{}
foreach ($name in $temporaryEnvironment) {
    $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
$securePassword = $null

try {
    if (-not (Test-Path -LiteralPath $encryptedPassword)) {
        if (Test-Path -LiteralPath $keystore) {
            throw 'The existing release keystore is missing its encrypted password file. Restore that file before building.'
        }
        $secretBytes = New-Object byte[] 32
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        try {
            $random.GetBytes($secretBytes)
            $securePassword = ConvertTo-SecureString ([Convert]::ToBase64String($secretBytes)) -AsPlainText -Force
        } finally {
            [Array]::Clear($secretBytes, 0, $secretBytes.Length)
            $random.Dispose()
        }
        ConvertFrom-SecureString $securePassword | Set-Content -LiteralPath $encryptedPassword -Encoding Ascii
    } else {
        $securePassword = ConvertTo-SecureString (Get-Content -LiteralPath $encryptedPassword -Raw).Trim()
    }

    $passwordBuffer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
    try {
        $env:PULSE_SIGNING_STORE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passwordBuffer)
        $env:PULSE_SIGNING_KEY_PASSWORD = $env:PULSE_SIGNING_STORE_PASSWORD
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passwordBuffer)
    }

    if (-not (Test-Path -LiteralPath $keystore)) {
        $temporaryKeystore = Join-Path $signing ('release-' + [Guid]::NewGuid().ToString('N') + '.keystore')
        try {
            & $keytool -genkeypair -alias $alias -keyalg RSA -keysize 3072 -validity 10000 `
                -storetype PKCS12 -keystore $temporaryKeystore `
                -storepass:env PULSE_SIGNING_STORE_PASSWORD -keypass:env PULSE_SIGNING_KEY_PASSWORD `
                -dname 'CN=Pulse City, O=Pulse City' -noprompt
            if ($LASTEXITCODE -ne 0) { throw 'Creating the release signing key failed.' }
            Move-Item -LiteralPath $temporaryKeystore -Destination $keystore
        } finally {
            if (Test-Path -LiteralPath $temporaryKeystore) { Remove-Item -LiteralPath $temporaryKeystore }
        }
    }

    if ($InitializeOnly) {
        Write-Output 'Pulse City release signing is ready for this Windows user.'
        return
    }

    $env:JAVA_HOME = $jdk
    if (-not $env:ANDROID_HOME -and -not $env:ANDROID_SDK_ROOT) {
        $androidSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
        if (Test-Path -LiteralPath $androidSdk) { $env:ANDROID_HOME = $androidSdk }
    }
    $env:PULSE_SIGNING_KEYSTORE = $keystore
    $env:PULSE_SIGNING_ALIAS = $alias
    Push-Location -LiteralPath $project
    try {
        & (Join-Path $project 'gradlew.bat') --no-daemon --no-configuration-cache :app:assembleRelease
        if ($LASTEXITCODE -ne 0) { throw 'Building the signed release APK failed.' }
    } finally {
        Pop-Location
    }
} finally {
    foreach ($name in $temporaryEnvironment) {
        [Environment]::SetEnvironmentVariable($name, $previousEnvironment[$name], 'Process')
    }
    if ($securePassword) { $securePassword.Dispose() }
    $lock.Dispose()
}
