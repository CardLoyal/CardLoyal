#Requires -Version 5.1
<#
.SYNOPSIS
    Интерактивная настройка подписи release-сборки CardLoyal.

.DESCRIPTION
    Создаёт (или проверяет) keystore, формирует значения для секретов GitHub
    и, если установлен gh, заливает их в репозиторий. Пароли не печатаются
    и не передаются аргументами командной строки keytool.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts/setup-release-signing.ps1

.EXAMPLE
    pwsh -File scripts/setup-release-signing.ps1 -Repo CardLoyal/CardLoyal -NoSecrets
#>
[CmdletBinding()]
param(
    [string]$Keystore = "release.keystore",
    [string]$Alias = "cardloyal",
    [string]$Repo = "CardLoyal/CardLoyal",
    [string]$DistinguishedName = "CN=CardLoyal, O=Kopchan, C=RU",
    [switch]$Force,
    [switch]$NoSecrets,
    [switch]$PrintValues
)

$ErrorActionPreference = "Stop"

function ConvertTo-PlainText {
    param([Parameter(Mandatory)][Security.SecureString]$Secure)
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secure)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
}

function Read-SecretText {
    param(
        [Parameter(Mandatory)][string]$Prompt,
        [switch]$AllowEmpty
    )
    while ($true) {
        $secure = Read-Host -Prompt $Prompt -AsSecureString
        $plain = ConvertTo-PlainText $secure
        if ($AllowEmpty -or -not [string]::IsNullOrEmpty($plain)) {
            return $plain
        }
        Write-Host "  Пароль не может быть пустым." -ForegroundColor Yellow
    }
}

function Read-NewSecret {
    param([Parameter(Mandatory)][string]$Prompt)
    while ($true) {
        $first = Read-SecretText $Prompt
        $second = Read-SecretText "Повторите пароль"
        if ($first -ceq $second) {
            return $first
        }
        Write-Host "  Пароли не совпадают, попробуйте ещё раз." -ForegroundColor Yellow
    }
}

function Read-Answer {
    param(
        [Parameter(Mandatory)][string]$Prompt,
        [bool]$DefaultYes = $true
    )
    $suffix = if ($DefaultYes) { "[Y/n]" } else { "[y/N]" }
    $answer = Read-Host "$Prompt $suffix"
    if ([string]::IsNullOrWhiteSpace($answer)) {
        return $DefaultYes
    }
    return $answer -match '^[yYдД]'
}

function Invoke-GhSecret {
    param(
        [Parameter(Mandatory)][string]$Name,
        [Parameter(Mandatory)][string]$Value
    )
    & gh secret set $Name --repo $Repo --body $Value
    if ($LASTEXITCODE -ne 0) {
        throw "Не удалось установить секрет $Name."
    }
    Write-Host "  ✓ $Name" -ForegroundColor Green
}

$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not (Test-Path (Join-Path $repoRoot "settings.gradle.kts"))) {
    throw "Скрипт должен находиться в каталоге <корень проекта>/scripts."
}

$keystorePath = if ([IO.Path]::IsPathRooted($Keystore)) {
    $Keystore
} else {
    Join-Path $repoRoot $Keystore
}

if (-not (Get-Command keytool -ErrorAction SilentlyContinue)) {
    throw "keytool не найден. Установите JDK 17+ и добавьте его bin в PATH."
}

Write-Host ""
Write-Host "CardLoyal — настройка подписи release" -ForegroundColor Cyan
Write-Host "Keystore: $keystorePath"
Write-Host ""

$exists = Test-Path $keystorePath
$generate = $false

if ($exists -and -not $Force) {
    Write-Host "Файл ключа уже существует." -ForegroundColor Yellow
    if (-not (Read-Answer "Использовать его?" $true)) {
        Write-Host "Отменено. Укажите другой путь через -Keystore."
        exit 0
    }
} else {
    $generate = $true
    if ($exists) {
        Write-Host "Ключ будет перезаписан (-Force)." -ForegroundColor Yellow
    }
}

$defaultAlias = $Alias
$aliasInput = Read-Host "Alias ключа [$defaultAlias]"
if (-not [string]::IsNullOrWhiteSpace($aliasInput)) {
    $Alias = $aliasInput.Trim()
}

if ($generate) {
    $dnInput = Read-Host "Отличительное имя (dname) [$DistinguishedName]"
    if (-not [string]::IsNullOrWhiteSpace($dnInput)) {
        $DistinguishedName = $dnInput.Trim()
    }

    Write-Host ""
    Write-Host "Придумайте пароль хранилища ключей." -ForegroundColor Cyan
    $storePassword = Read-NewSecret "Пароль хранилища"

    Write-Host ""
    Write-Host "Пароль самого ключа. Enter — как у хранилища." -ForegroundColor Cyan
    $keyPassword = Read-SecretText "Пароль ключа (Enter — как у хранилища)" -AllowEmpty
    if ([string]::IsNullOrEmpty($keyPassword)) {
        $keyPassword = $storePassword
    }

    if (Test-Path $keystorePath) {
        $backup = "$keystorePath.bak-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
        Copy-Item $keystorePath $backup
        Write-Host "  Старый ключ сохранён: $backup" -ForegroundColor Yellow
        Remove-Item $keystorePath -Force
    }

    Write-Host ""
    Write-Host "Генерирую ключ RSA 4096..." -ForegroundColor Cyan
    $env:CARDLOYAL_SETUP_STORE_PASS = $storePassword
    $env:CARDLOYAL_SETUP_KEY_PASS = $keyPassword
    try {
        & keytool -genkeypair -v `
            -keystore $keystorePath `
            -alias $Alias `
            -keyalg RSA `
            -keysize 4096 `
            -validity 10000 `
            -dname $DistinguishedName `
            -storepass:env CARDLOYAL_SETUP_STORE_PASS `
            -keypass:env CARDLOYAL_SETUP_KEY_PASS
        if ($LASTEXITCODE -ne 0) {
            throw "keytool не смог создать ключ (код $LASTEXITCODE)."
        }
    }
    finally {
        Remove-Item Env:\CARDLOYAL_SETUP_STORE_PASS -ErrorAction SilentlyContinue
        Remove-Item Env:\CARDLOYAL_SETUP_KEY_PASS -ErrorAction SilentlyContinue
    }
}
else {
    $storePassword = Read-SecretText "Пароль хранилища ключей"

    Write-Host ""
    Write-Host "Пароль самого ключа. Enter — как у хранилища." -ForegroundColor Cyan
    $keyPassword = Read-SecretText "Пароль ключа (Enter — как у хранилища)" -AllowEmpty
    if ([string]::IsNullOrEmpty($keyPassword)) {
        $keyPassword = $storePassword
    }
}

Write-Host ""
Write-Host "Проверяю ключ и alias..." -ForegroundColor Cyan
$env:CARDLOYAL_SETUP_STORE_PASS = $storePassword
try {
    & keytool -list -keystore $keystorePath -alias $Alias `
        -storepass:env CARDLOYAL_SETUP_STORE_PASS | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Не удалось открыть ключ или alias '$Alias' не найден."
    }
}
finally {
    Remove-Item Env:\CARDLOYAL_SETUP_STORE_PASS -ErrorAction SilentlyContinue
}
Write-Host "  ✓ ключ и alias в порядке" -ForegroundColor Green

$base64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystorePath))
$canGh = [bool](Get-Command gh -ErrorAction SilentlyContinue)
$useGh = $false

if (-not $NoSecrets -and $canGh) {
    Write-Host ""
    if (Read-Answer "Залить секреты в GitHub ($Repo) через gh?" $true) {
        & gh auth status | Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw "gh не авторизован. Выполните: gh auth login"
        }
        $useGh = $true
    }
}

if ($useGh) {
    Write-Host ""
    Write-Host "Записываю секреты GitHub..." -ForegroundColor Cyan
    Invoke-GhSecret "RELEASE_KEYSTORE_BASE64" $base64
    Invoke-GhSecret "RELEASE_KEY_ALIAS" $Alias

    Write-Host ""
    $savePasswords = Read-Answer "Сохранить пароли в секретах GitHub? (удобно для релизов, но пароль будет храниться в GitHub)" $false
    if ($savePasswords) {
        Invoke-GhSecret "RELEASE_KEYSTORE_PASSWORD" $storePassword
        Invoke-GhSecret "RELEASE_KEY_PASSWORD" $keyPassword
    }
    else {
        Write-Host "Пароль нужно будет вводить при каждом запуске Release." -ForegroundColor Yellow
    }

    Write-Host ""
    Write-Host "Секреты репозитория:" -ForegroundColor Cyan
    & gh secret list --repo $Repo
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  Не удалось получить список, но значения выше отправлены." -ForegroundColor Yellow
    }
}
else {
    Write-Host ""
    Write-Host "Скопируйте значения в GitHub → Settings → Secrets and variables → Actions:" -ForegroundColor Cyan
    Write-Host ""
    Write-Host "RELEASE_KEYSTORE_BASE64" -ForegroundColor Yellow
    Write-Output $base64
    Write-Host ""
    Write-Host "RELEASE_KEY_ALIAS" -ForegroundColor Yellow
    Write-Output $Alias
    Write-Host ""
    if ($PrintValues) {
        Write-Host "RELEASE_KEYSTORE_PASSWORD (необязательно)" -ForegroundColor Yellow
        Write-Output $storePassword
        Write-Host "RELEASE_KEY_PASSWORD (необязательно)" -ForegroundColor Yellow
        Write-Output $keyPassword
        Write-Host ""
    }
    else {
        Write-Host "Пароли не печатаются. Их можно вводить при каждом запуске Release." -ForegroundColor Yellow
    }
}

$relative = $keystorePath
if ($relative.StartsWith($repoRoot, [StringComparison]::OrdinalIgnoreCase)) {
    $relative = $relative.Substring($repoRoot.Length).TrimStart([char[]]@('\', '/'))
}
Write-Host ""
Write-Host "Готово." -ForegroundColor Green
Write-Host "Keystore: $keystorePath"
Write-Host "Alias:    $Alias"
Write-Host ""
Write-Host "Сохраните keystore и пароль в надёжном месте." -ForegroundColor Yellow
Write-Host "Потеря ключа сделает невозможной установку обновлений поверх текущей версии."
if ($relative -ne $keystorePath) {
    Write-Host "В репозиторий файл ключа не попадёт: *.keystore и *.jks в .gitignore."
}