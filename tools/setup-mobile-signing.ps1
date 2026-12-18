# One-time Soky Tube Mobile signing setup. Run on your own Windows PC.
# Never commit or share the private keystore or its password.
[CmdletBinding()]
param(
    [string]$KeyDirectory = (Join-Path $env:USERPROFILE 'SokyTubeSigning')
)
$ErrorActionPreference = 'Stop'
$Repo = 'zenzehar/Soky-Tube'
$Alias = 'sokytube-mobile'
$PinName = 'SOKY_MOBILE_CERT_SHA256'
$SecretNames = @('SOKY_MOBILE_KEYSTORE_B64','SOKY_MOBILE_STORE_PASSWORD','SOKY_MOBILE_KEY_PASSWORD')
$Gh = (Get-Command gh -ErrorAction SilentlyContinue)
if (-not $Gh) { throw 'Install GitHub CLI: winget install --id GitHub.cli -e. Open a new PowerShell window.' }
$GhPath = $Gh.Source
$KeytoolCmd = Get-Command keytool -ErrorAction SilentlyContinue
if ($KeytoolCmd) { $Keytool = $KeytoolCmd.Source }
elseif ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\keytool.exe'))) {
    $Keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe'
}
elseif (Test-Path 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe') {
    $Keytool = 'C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe'
}
else { throw 'Install JDK 17 or set JAVA_HOME, then rerun this script.' }
function Convert-Secret([Security.SecureString]$Secure) {
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
}
function Set-GhSecret([string]$Name,[string]$Value) {
    # Send the secret via stdin, never command-line arguments or console output.
    $info = New-Object System.Diagnostics.ProcessStartInfo
    $info.FileName = $GhPath
    $info.Arguments = "secret set $Name --repo $Repo"
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    $proc = [System.Diagnostics.Process]::Start($info)
    try {
        $proc.StandardInput.Write($Value)
        $proc.StandardInput.Close()
        $proc.WaitForExit()
        if ($proc.ExitCode -ne 0) { throw "GitHub secret upload failed: $Name" }
    } finally { $proc.Dispose() }
}
& $GhPath auth status --hostname github.com
if ($LASTEXITCODE -ne 0) { throw 'Run gh auth login --hostname github.com first, using the repository owner account.' }
$raw = & $GhPath variable list --repo $Repo --json name,value
if ($LASTEXITCODE -ne 0) { throw 'Unable to read repository variables. Verify GitHub access.' }
$vars = @($raw | ConvertFrom-Json)
$pin = ($vars | Where-Object { $_.name -eq $PinName } | Select-Object -First 1).value
$raw = & $GhPath secret list --repo $Repo --json name
if ($LASTEXITCODE -ne 0) { throw 'Unable to read repository secret names.' }
$existing = @($raw | ConvertFrom-Json | Where-Object { $SecretNames -contains $_.name })
if (-not $pin -and $existing.Count -gt 0) { throw 'Existing signing secrets without a certificate pin; refusing to replace them. Investigate before continuing.' }
$KeyDirectory = [IO.Path]::GetFullPath($KeyDirectory)
$KeyFile = Join-Path $KeyDirectory 'sokytube-mobile.p12'
$CertFile = Join-Path $KeyDirectory 'sokytube-mobile-cert.der'
$NewKey = -not (Test-Path -LiteralPath $KeyFile)
if ($NewKey -and $pin) { throw "A certificate is already pinned on GitHub. Restore the original keystore to $KeyFile; no new key will be created." }
New-Item -ItemType Directory -Path $KeyDirectory -Force | Out-Null
Write-Host "Private keystore location: $KeyFile"
Write-Host 'Keep a separate encrypted offline backup and store the password in your password manager.'
if ($NewKey) {
    Write-Host 'Choose a strong password of 24 to 128 characters using A-Z, a-z, 0-9, underscore or hyphen.'
    $password = Convert-Secret (Read-Host 'New keystore password' -AsSecureString)
    $confirmation = Convert-Secret (Read-Host 'Confirm password' -AsSecureString)
    if ($password -cne $confirmation) { throw 'Passwords do not match.' }
    $confirmation = $null
} else {
    $password = Convert-Secret (Read-Host 'Existing keystore password' -AsSecureString)
}
if ($password -cnotmatch '^[A-Za-z0-9_-]{24,128}$') { throw 'Password must contain 24 to 128 characters from A-Z, a-z, 0-9, underscore or hyphen.' }
try {
    $env:SOKY_SETUP_PASSWORD = $password
    if ($NewKey) {
        & $Keytool -genkeypair -keystore $KeyFile -storetype PKCS12 -alias $Alias -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 36500 -dname 'CN=Soky Tube Mobile, O=Soky Tube' -storepass:env SOKY_SETUP_PASSWORD -keypass:env SOKY_SETUP_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw 'Key generation failed.' }
    }
    & $Keytool -exportcert -keystore $KeyFile -storetype PKCS12 -alias $Alias -storepass:env SOKY_SETUP_PASSWORD -file $CertFile
    if ($LASTEXITCODE -ne 0) { throw 'Certificate export failed.' }
    $fingerprint = (Get-FileHash -LiteralPath $CertFile -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($pin -and $pin.ToLowerInvariant() -cne $fingerprint) { throw 'Local certificate does not match the pinned certificate. No secrets were changed.' }
    Write-Host "Certificate SHA-256: $fingerprint"
    $answer = Read-Host "Upload this signing key to encrypted GitHub Actions secrets for $Repo? Type YES"
    if ($answer -cne 'YES') { throw 'Upload cancelled. Your local keystore has been retained.' }
    if (-not $pin) {
        & $GhPath variable set $PinName --repo $Repo --body $fingerprint
        if ($LASTEXITCODE -ne 0) { throw 'Could not pin the certificate fingerprint.' }
    }
    $base64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($KeyFile))
    Set-GhSecret $SecretNames[0] $base64
    Set-GhSecret $SecretNames[1] $password
    Set-GhSecret $SecretNames[2] $password
    Set-Content -LiteralPath (Join-Path $KeyDirectory 'CERTIFICATE_SHA256.txt') -Value $fingerprint -Encoding ascii
    Write-Host 'Signing secrets and certificate pin configured successfully.'
    Write-Host 'Back up the private keystore and its password securely. Never delete or regenerate this key.'
    Write-Host 'Next: open GitHub Actions and re-run the signing migration workflow.'
    Write-Host 'https://github.com/zenzehar/Soky-Tube/actions'
} finally {
    Remove-Item Env:SOKY_SETUP_PASSWORD -ErrorAction SilentlyContinue
    $password = $null
    $base64 = $null
}
