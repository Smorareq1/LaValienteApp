<#
.SYNOPSIS
Publica una versión nueva de la app: la compila, la firma y la sube al servidor.

.DESCRIPTION
Es todo lo que hay que hacer para que a los teléfonos les salga el botón
«Actualizar». El número de versión sube solo.

    .\publicar.ps1

Si algo falla a medio camino no pasa nada: ningún teléfono se entera hasta que el
archivo llegó completo. Se vuelve a correr y ya.

.PARAMETER Notas
Qué cambió, en una o dos frases. Sale en los teléfonos junto al botón.

.PARAMETER Version
El nombre de la versión, por ejemplo 2.1.0. Sin esto sube el último número.

.PARAMETER Variante
release es la del negocio. prueba sube «Valiente Prueba» al servidor de dev.json.

.PARAMETER Credencial
Usuario y contraseña de un administrador. Sin esto se preguntan.

.PARAMETER SinPreguntar
No pide confirmación.
#>
[CmdletBinding()]
param(
    [string] $Notas,
    [ValidatePattern('^\d+\.\d+\.\d+$')] [string] $Version,
    [ValidateSet('release', 'prueba')] [string] $Variante = 'release',
    [pscredential] $Credencial,
    [switch] $SinPreguntar
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.Net.Http
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$native = Join-Path $PSScriptRoot 'native'
$versionFile = Join-Path $native 'version.properties'

function Stop-Here([string] $Text) {
    Write-Host ''
    Write-Host $Text -ForegroundColor Red
    exit 1
}

function Read-Version {
    $text = [IO.File]::ReadAllText($versionFile)
    [pscustomobject]@{
        Text = $text
        Code = [int] [regex]::Match($text, '(?m)^code=(\d+)').Groups[1].Value
        Name = [regex]::Match($text, '(?m)^name=(\d+\.\d+\.\d+)').Groups[1].Value
    }
}

function Write-Version([string] $Text, [int] $Code, [string] $Name) {
    $new = [regex]::Replace($Text, '(?m)^code=\d+', "code=$Code")
    $new = [regex]::Replace($new, '(?m)^name=[\d.]+', "name=$Name")
    [IO.File]::WriteAllText($versionFile, $new, (New-Object Text.UTF8Encoding $false))
}

$client = New-Object Net.Http.HttpClient
$client.Timeout = [TimeSpan]::FromMinutes(20)

# Devuelve siempre Status y Body: qué significa cada respuesta lo decide quien pregunta.
function Send-Request([string] $Method, [string] $Path, $Content, [string] $Token) {
    $request = New-Object Net.Http.HttpRequestMessage ([Net.Http.HttpMethod]::new($Method)), "$server/api/v1/$Path"
    if ($Token) { $request.Headers.Authorization = New-Object Net.Http.Headers.AuthenticationHeaderValue 'Bearer', $Token }
    if ($Content) { $request.Content = $Content }
    try {
        $response = $client.SendAsync($request).GetAwaiter().GetResult()
        $text = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    } catch {
        Stop-Here "No se pudo hablar con $server. Revisá el internet y que el servidor esté encendido."
    }
    $body = $null
    if ($text) { try { $body = $text | ConvertFrom-Json } catch { $body = $null } }
    [pscustomobject]@{ Status = [int] $response.StatusCode; Body = $body }
}

function Get-Detail($Answer) {
    if ($Answer.Body -and $Answer.Body.PSObject.Properties['detail']) { return ($Answer.Body.detail | Out-String).Trim() }
    "respuesta $($Answer.Status)"
}

# --- Que esté todo antes de empezar -----------------------------------------

if (-not (Test-Path (Join-Path $native 'keystore.properties')) -or -not (Test-Path (Join-Path $native 'lavaliente.jks'))) {
    Stop-Here @'
Falta la llave de firma. Copiá lavaliente.jks y keystore.properties, desde la
copia de respaldo, a la carpeta native. No crees una nueva: los teléfonos solo
aceptan actualizaciones firmadas con la misma llave.
'@
}

$configName = if ($Variante -eq 'release') { 'prod.json' } else { 'dev.json' }
$configFile = Join-Path $PSScriptRoot $configName
if (-not (Test-Path $configFile)) { Stop-Here "Falta $configName con la dirección del servidor. La plantilla es $configName.example." }
$server = ([IO.File]::ReadAllText($configFile) | ConvertFrom-Json).API_BASE_URL.TrimEnd('/')
if ($Variante -eq 'release' -and ($server -notlike 'https://*' -or $server -like '*TU-SERVICIO*')) {
    Stop-Here "La dirección de prod.json no parece la del servidor de verdad: $server"
}
# Así llama el emulador a esta computadora.
$server = $server.Replace('//10.0.2.2', '//localhost')

if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $studio = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (-not (Test-Path $studio)) { Stop-Here 'No encuentro Java. Instalá Android Studio o definí JAVA_HOME.' }
    $env:JAVA_HOME = $studio
}

# --- Qué versión toca -------------------------------------------------------

$package = 'gt.lavaliente.app'
if ($Variante -eq 'prueba') { $package += '.prueba' }

$answer = Send-Request 'GET' "app/releases/latest?package=$package"
$published = 0
if ($answer.Status -eq 200) {
    $published = [int] $answer.Body.version_code
    Write-Host "Publicada ahora: $($answer.Body.version_name) ($published)"
} elseif ($answer.Status -eq 404 -and (Get-Detail $answer) -like 'No release*') {
    Write-Host 'Todavía no hay ninguna versión publicada.'
} elseif ($answer.Status -eq 404) {
    Stop-Here "El servidor $server todavía no sabe de actualizaciones. Primero hay que desplegar el backend nuevo."
} else {
    Stop-Here "El servidor no contestó bien: $(Get-Detail $answer)"
}

$local = Read-Version
$code = $local.Code
$name = $local.Name
if ($code -le $published) {
    $code = $published + 1
    $parts = $name.Split('.')
    $name = "$($parts[0]).$($parts[1]).$([int] $parts[2] + 1)"
}
if ($Version) { $name = $Version }

if (-not $PSBoundParameters.ContainsKey('Notas') -and -not $SinPreguntar) {
    $Notas = Read-Host '¿Qué cambió? Sale en los teléfonos (Enter para dejarlo vacío)'
}
$Notas = "$Notas".Trim()
if ($Notas.Length -gt 500) { Stop-Here 'Las notas no pueden pasar de 500 letras.' }

Write-Host ''
Write-Host "  Versión   $name ($code)"
Write-Host "  Servidor  $server"
if ($Notas) { Write-Host "  Cambios   $Notas" }
Write-Host ''
if (-not $SinPreguntar) {
    $yes = Read-Host 'A todos los teléfonos les va a salir «Actualizar». ¿La publico? (s/n)'
    if ($yes -notmatch '^\s*s') { Stop-Here 'No se publicó nada.' }
}

# --- Entrar, antes de gastar tiempo compilando ------------------------------

if (-not $Credencial) {
    $user = Read-Host 'Usuario administrador'
    $secret = Read-Host 'Contraseña' -AsSecureString
    $Credencial = New-Object pscredential $user, $secret
}

function Open-Session {
    $plain = $Credencial.GetNetworkCredential()
    $json = @{ identifier = $Credencial.UserName.Trim(); password = $plain.Password } | ConvertTo-Json
    $body = New-Object Net.Http.StringContent $json, ([Text.Encoding]::UTF8), 'application/json'
    $answer = Send-Request 'POST' 'auth/login' $body
    if ($answer.Status -eq 401) { Stop-Here 'El usuario o la contraseña no coinciden.' }
    if ($answer.Status -ne 200) { Stop-Here "No se pudo entrar: $(Get-Detail $answer)" }
    $answer.Body.access_token
}

$token = Open-Session
$me = Send-Request 'GET' 'auth/me' $null $token
$can = @($me.Body.permissions)
if ($can -notcontains 'app_releases.publish' -and $can -notcontains '*.*') {
    [void] (Send-Request 'POST' 'auth/logout' $null $token)
    Stop-Here 'Ese usuario no puede publicar. Tiene que ser un administrador.'
}
[void] (Send-Request 'POST' 'auth/logout' $null $token)

# --- Compilar ---------------------------------------------------------------

Write-Version $local.Text $code $name
$task = if ($Variante -eq 'release') { ':app:assembleRelease' } else { ':app:assemblePrueba' }
Write-Host 'Compilando. Tarda unos minutos.'
$timer = [Diagnostics.Stopwatch]::StartNew()
Push-Location $native
try { & .\gradlew.bat $task '--console=plain' '-q' } finally { Pop-Location }
if ($LASTEXITCODE -ne 0) {
    Write-Version $local.Text $local.Code $local.Name
    Stop-Here 'No compiló. No se publicó nada; el error está arriba.'
}

$folder = Join-Path $native "app\build\outputs\apk\$Variante"
$built = [IO.File]::ReadAllText((Join-Path $folder 'output-metadata.json')) | ConvertFrom-Json
$element = @($built.elements)[0]
if ($built.applicationId -ne $package -or $element.versionCode -ne $code -or $element.versionName -ne $name) {
    Stop-Here "Lo que se compiló no es lo que se iba a publicar: $($built.applicationId) $($element.versionName) ($($element.versionCode))."
}
$apk = Join-Path $folder $element.outputFile
$megas = [math]::Round((Get-Item $apk).Length / 1MB, 1)
Write-Host "Lista en $([int] $timer.Elapsed.TotalSeconds) segundos. Subiendo $megas MB."

# --- Subir ------------------------------------------------------------------

# Otra sesión: la de antes pudo vencerse mientras compilaba.
$token = Open-Session
$form = New-Object Net.Http.MultipartFormDataContent
$fields = [ordered]@{ package = $package; version_code = "$code"; version_name = $name }
if ($Notas) { $fields['notes'] = $Notas }
foreach ($field in $fields.GetEnumerator()) {
    $form.Add((New-Object Net.Http.StringContent $field.Value, ([Text.Encoding]::UTF8)), $field.Key)
}
$stream = [IO.File]::OpenRead($apk)
try {
    $file = New-Object Net.Http.StreamContent $stream
    $file.Headers.ContentType = 'application/vnd.android.package-archive'
    $form.Add($file, 'file', "LaValiente-$name.apk")
    $answer = Send-Request 'POST' 'app/releases' $form $token
} finally {
    $stream.Dispose()
}
[void] (Send-Request 'POST' 'auth/logout' $null $token)
if ($answer.Status -ne 201) { Stop-Here "El servidor no la aceptó: $(Get-Detail $answer)" }

Write-Host ''
Write-Host "Publicada la $name. A los teléfonos les sale «Actualizar» al abrir la app." -ForegroundColor Green
if ($Variante -eq 'release') { Write-Host "Para instalarla por primera vez, abrí esto en el teléfono: $server/app" }
if ($code -ne $local.Code -or $name -ne $local.Name) { Write-Host 'Guardá en git el cambio de native/version.properties.' }
