# The file engine's Windows PDF helper (specs/file-engine.md, "PDF").
# Runs in Windows PowerShell 5.1 (part of every Windows 10 and 11), started by the JVM with
# -EncodedCommand (so no script file and no execution policy is involved), one process per call.
# It uses the OS's own renderer, Windows.Data.Pdf (WinRT); no PDF library.
# Same protocol as the macOS helper (native/pdf/ks_pdf_mac.c), with the arguments in environment
# variables: KS_PDF_MODE (info|render), KS_PDF_SRC (a file path, or "-" for the PDF bytes on
# stdin), KS_PDF_MAX_PAGES, KS_PDF_PAGE (0-based), KS_PDF_W, KS_PDF_H.
# info writes "OK <pageCount>" then "<widthPt> <heightPt>" per page; render writes one PNG.
# Exit codes: 0 ok, 2 usage, 10 malformed, 11 password protected, 12 page out of range,
# 13 too many pages, 14 render failed. Windows.Data.Pdf only rasterises: no PDF JavaScript,
# no link or launch action, no connection.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

function Fail([int]$code, [string]$message) {
    [Console]::Error.WriteLine($message)
    exit $code
}

try {
    Add-Type -AssemblyName System.Runtime.WindowsRuntime
    $null = [Windows.Data.Pdf.PdfDocument, Windows.Data.Pdf, ContentType = WindowsRuntime]
    $null = [Windows.Data.Pdf.PdfPageRenderOptions, Windows.Data.Pdf, ContentType = WindowsRuntime]
    $null = [Windows.Storage.Streams.InMemoryRandomAccessStream, Windows.Storage.Streams, ContentType = WindowsRuntime]
} catch {
    Fail 14 ("Windows.Data.Pdf is not available: " + $_.Exception.Message)
}

$extensions = [System.WindowsRuntimeSystemExtensions].GetMethods()
$asTaskOperation = $extensions | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
} | Select-Object -First 1
$asTaskAction = $extensions | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncAction'
} | Select-Object -First 1

function Await($operation, [Type]$resultType) {
    $task = $asTaskOperation.MakeGenericMethod($resultType).Invoke($null, @($operation))
    $null = $task.Wait(-1)
    $task.Result
}

function AwaitAction($action) {
    $task = $asTaskAction.Invoke($null, @($action))
    $null = $task.Wait(-1)
}

function Write-Out([byte[]]$bytes) {
    $out = [Console]::OpenStandardOutput()
    $out.Write($bytes, 0, $bytes.Length)
    $out.Flush()
}

$mode = $env:KS_PDF_MODE
$src = $env:KS_PDF_SRC
if (($mode -ne 'info' -and $mode -ne 'render') -or [string]::IsNullOrEmpty($src)) {
    Fail 2 'usage: KS_PDF_MODE=info|render KS_PDF_SRC=<path>|-'
}

# Load the document from memory or from the file, never through a broker or the network.
try {
    if ($src -eq '-') {
        $memory = New-Object System.IO.MemoryStream
        [Console]::OpenStandardInput().CopyTo($memory)
        $null = $memory.Seek(0, [System.IO.SeekOrigin]::Begin)
        $source = $memory
    } else {
        $source = [System.IO.File]::OpenRead($src)
    }
    $stream = [System.IO.WindowsRuntimeStreamExtensions]::AsRandomAccessStream($source)
} catch {
    Fail 10 ("Could not read the PDF: " + $_.Exception.GetBaseException().Message)
}

try {
    $doc = Await ([Windows.Data.Pdf.PdfDocument]::LoadFromStreamAsync($stream)) ([Windows.Data.Pdf.PdfDocument])
} catch {
    $base = $_.Exception.GetBaseException()
    # 0x8007052B: ERROR_WRONG_PASSWORD, the document needs a password.
    if ($base.HResult -eq -2147023573) { Fail 11 'The PDF needs a password.' }
    Fail 10 ("Not a readable PDF: " + $base.Message)
}

$count = [int]$doc.PageCount
if ($count -le 0) { Fail 10 'The PDF has no pages.' }

# Windows gives page sizes in device-independent pixels (1/96 inch); the protocol uses points.
$toPoints = 72.0 / 96.0
$culture = [System.Globalization.CultureInfo]::InvariantCulture

if ($mode -eq 'info') {
    if ($count -gt [int]$env:KS_PDF_MAX_PAGES) { Fail 13 'The PDF has more pages than allowed.' }
    $text = New-Object System.Text.StringBuilder
    $null = $text.Append("OK $count`n")
    for ($i = 0; $i -lt $count; $i++) {
        $page = $doc.GetPage([uint32]$i)
        $size = $page.Size
        $null = $text.Append(($size.Width * $toPoints).ToString('0.000', $culture))
        $null = $text.Append(' ')
        $null = $text.Append(($size.Height * $toPoints).ToString('0.000', $culture))
        $null = $text.Append("`n")
        $page.Dispose()
    }
    Write-Out ([System.Text.Encoding]::ASCII.GetBytes($text.ToString()))
    exit 0
}

$index = [int]$env:KS_PDF_PAGE
$width = [int]$env:KS_PDF_W
$height = [int]$env:KS_PDF_H
if ($index -lt 0 -or $index -ge $count) { Fail 12 'No such page.' }
if ($width -le 0 -or $height -le 0) { Fail 2 'Bad image size.' }

try {
    $page = $doc.GetPage([uint32]$index)
    $options = New-Object Windows.Data.Pdf.PdfPageRenderOptions
    $options.DestinationWidth = [uint32]$width
    $options.DestinationHeight = [uint32]$height
    $png = New-Object Windows.Storage.Streams.InMemoryRandomAccessStream
    # The default encoder of RenderToStreamAsync is PNG.
    AwaitAction ($page.RenderToStreamAsync($png, $options))
    $page.Dispose()
    $read = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($png.GetInputStreamAt(0))
    $bytes = New-Object System.IO.MemoryStream
    $read.CopyTo($bytes)
    Write-Out ($bytes.ToArray())
    exit 0
} catch {
    Fail 14 ("Could not render the page: " + $_.Exception.GetBaseException().Message)
}
