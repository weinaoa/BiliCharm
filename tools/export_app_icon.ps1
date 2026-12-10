param([Parameter(Mandatory = $true)][string]$Source)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$workspace = Split-Path -Parent $PSScriptRoot
$relativeTarget = 'app\src\main\res\drawable-nodpi\ic_launcher_artwork.png'
$target = Join-Path $workspace $relativeTarget
$sourcePath = (Resolve-Path -LiteralPath $Source).Path
$inputImage = [System.Drawing.Image]::FromFile($sourcePath)
try {
    $image = [System.Drawing.Bitmap]::new($inputImage)
} finally {
    $inputImage.Dispose()
}

try {
    $bitmap = [System.Drawing.Bitmap]::new(512, 512, [System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    try {
        $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
        $attributes = [System.Drawing.Imaging.ImageAttributes]::new()
        try {
            $attributes.SetWrapMode([System.Drawing.Drawing2D.WrapMode]::TileFlipXY)
            $graphics.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
            $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
            $graphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
            $rectangle = [System.Drawing.Rectangle]::new(0, 0, 512, 512)
            $graphics.DrawImage($image, $rectangle, 0, 0, $image.Width, $image.Height,
                [System.Drawing.GraphicsUnit]::Pixel, $attributes)
            New-Item -ItemType Directory -Force -Path (Split-Path -Parent $target) | Out-Null
            $bitmap.Save($target, [System.Drawing.Imaging.ImageFormat]::Png)
            Write-Output "$relativeTarget (512 x 512)"
        } finally {
            $graphics.Dispose()
            $attributes.Dispose()
        }
    } finally {
        $bitmap.Dispose()
    }
} finally {
    $image.Dispose()
}
