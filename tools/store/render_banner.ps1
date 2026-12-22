param(
    [string]$Out,
    [string]$Title,
    [string]$Tagline,
    [string]$Background,
    [string]$IconPng
)
# Google Play feature graphic, 1024x500: storm landscape + navy veil + painted lightning and
# rain on the right, app icon and title on the left.
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = 'Stop'
$W = 1024; $H = 500

function C([string]$hex, [int]$a = 255) { [System.Drawing.Color]::FromArgb($a, [System.Drawing.ColorTranslator]::FromHtml($hex)) }
function PF($x, $y) { New-Object System.Drawing.PointF ([float]$x), ([float]$y) }

$bmp = New-Object System.Drawing.Bitmap $W, $H, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit

# 1. Landscape band: the ridge line sits at ~y1010-1080 of the 1080x2340 source.
$src = [System.Drawing.Image]::FromFile($Background)
$scale = $W / $src.Width
$srcH = $H / $scale
$srcY = 1060 - $srcH * 0.62
$g.DrawImage($src, (New-Object System.Drawing.RectangleF 0, 0, $W, $H), (New-Object System.Drawing.RectangleF 0, ([float]$srcY), $src.Width, ([float]$srcH)), [System.Drawing.GraphicsUnit]::Pixel)
$src.Dispose()

# 2. Navy veil: strong on the left (text), lighter on the right (lightning).
$veil = New-Object System.Drawing.Drawing2D.LinearGradientBrush (PF 0 0), (PF $W 0), (C '#0B0E16' 235), (C '#1B2740' 90)
$blend = New-Object System.Drawing.Drawing2D.ColorBlend 3
$blend.Colors = [System.Drawing.Color[]]@((C '#0B0E16' 240), (C '#111A2B' 200), (C '#1B2740' 70))
$blend.Positions = [float[]]@(0.0, 0.45, 1.0)
$veil.InterpolationColors = $blend
$g.FillRectangle($veil, 0, 0, $W, $H)
$bottom = New-Object System.Drawing.Drawing2D.LinearGradientBrush (PF 0 ($H * 0.55)), (PF 0 $H), (C '#0B0E16' 0), (C '#0B0E16' 200)
$g.FillRectangle($bottom, 0, [int]($H * 0.55), $W, [int]($H * 0.45) + 1)

$rnd = New-Object System.Random 7

# 3. Sky glow where the main bolt strikes.
$glowPath = New-Object System.Drawing.Drawing2D.GraphicsPath
$glowPath.AddEllipse(660, -170, 480, 480)
$glow = New-Object System.Drawing.Drawing2D.PathGradientBrush $glowPath
$glow.CenterColor = C '#9CC4FF' 110
$glow.SurroundColors = [System.Drawing.Color[]]@((C '#9CC4FF' 0))
$g.FillPath($glow, $glowPath)

# 4. Lightning: jagged polylines drawn as glow layers + white core.
function Bolt([float]$x, [float]$y, [float]$endY, [float]$jitter, [float]$width, [int]$depth) {
    $pts = New-Object System.Collections.Generic.List[System.Drawing.PointF]
    $pts.Add((PF $x $y))
    $cx = $x; $cy = $y
    while ($cy -lt $endY) {
        $cy += 10 + $rnd.NextDouble() * 16
        $cx += ($rnd.NextDouble() - 0.45) * $jitter
        $pts.Add((PF $cx $cy))
        if ($depth -gt 0 -and $rnd.NextDouble() -lt 0.10) {
            Bolt $cx $cy ($cy + 60 + $rnd.NextDouble() * 70) ($jitter * 0.9) ($width * 0.5) ($depth - 1)
        }
    }
    $arr = $pts.ToArray()
    foreach ($layer in @(@(14, 18), @(8, 40), @(4, 90))) {
        $pen = New-Object System.Drawing.Pen ((C '#8FB8FF' $layer[1])), ([float]($width * $layer[0] / 2))
        $pen.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
        $g.DrawLines($pen, $arr)
    }
    $core = New-Object System.Drawing.Pen ((C '#FFFFFF' 245)), ([float]$width)
    $core.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
    $g.DrawLines($core, $arr)
}
Bolt 905 -10 320 30 3.2 2
Bolt 990 -10 240 22 1.8 1

# 5. Rain streaks (wind-slanted), denser on the right.
for ($i = 0; $i -lt 260; $i++) {
    $x = 260 + [Math]::Pow($rnd.NextDouble(), 0.7) * 800
    $y = $rnd.NextDouble() * $H
    $len = 14 + $rnd.NextDouble() * 22
    $a = [int](35 + $rnd.NextDouble() * 70)
    $pen = New-Object System.Drawing.Pen ((C '#CFE6FF' $a)), ([float](1 + $rnd.NextDouble() * 0.8))
    $g.DrawLine($pen, [float]$x, [float]$y, [float]($x - $len * 0.28), [float]($y + $len))
}

# 6. App icon (rounded square with a soft shadow).
$iconSize = 148; $ix = 64; $iy = [int](($H - $iconSize) / 2) - 6
function RoundRect($x, $y, $w, $h, $r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.AddArc($x, $y, 2 * $r, 2 * $r, 180, 90)
    $p.AddArc($x + $w - 2 * $r, $y, 2 * $r, 2 * $r, 270, 90)
    $p.AddArc($x + $w - 2 * $r, $y + $h - 2 * $r, 2 * $r, 2 * $r, 0, 90)
    $p.AddArc($x, $y + $h - 2 * $r, 2 * $r, 2 * $r, 90, 90)
    $p.CloseFigure(); $p
}
for ($k = 8; $k -ge 1; $k--) {
    $sh = RoundRect ($ix - $k + 2) ($iy - $k + 8) ($iconSize + 2 * $k) ($iconSize + 2 * $k) (34 + $k)
    $g.FillPath((New-Object System.Drawing.SolidBrush (C '#000000' 10)), $sh)
}
$icon = [System.Drawing.Image]::FromFile($IconPng)
$clip = RoundRect $ix $iy $iconSize $iconSize 34
$state = $g.Save()
$g.SetClip($clip)
$g.DrawImage($icon, $ix, $iy, $iconSize, $iconSize)
$g.Restore($state)
$icon.Dispose()
$g.DrawPath((New-Object System.Drawing.Pen ((C '#FFFFFF' 40)), 1.5), $clip)

# 7. Title + tagline, auto-shrinking the title to fit before the lightning.
$tx = $ix + $iconSize + 34
$maxW = 500
$family = New-Object System.Drawing.FontFamily 'Segoe UI Semibold'
$size = 54
do {
    $font = New-Object System.Drawing.Font $family, ([float]$size), ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
    $tw = $g.MeasureString($Title, $font).Width
    $size -= 2
} while ($tw -gt $maxW -and $size -gt 30)
$titleH = $g.MeasureString($Title, $font).Height
$tagFont = New-Object System.Drawing.Font 'Segoe UI', 25, ([System.Drawing.FontStyle]::Regular), ([System.Drawing.GraphicsUnit]::Pixel)
$tagH = $g.MeasureString($Tagline, $tagFont).Height
$blockTop = $iy + ($iconSize - ($titleH + $tagH + 4)) / 2
$g.DrawString($Title, $font, (New-Object System.Drawing.SolidBrush (C '#000000' 90)), [float]($tx + 2), [float]($blockTop + 3))
$g.DrawString($Title, $font, (New-Object System.Drawing.SolidBrush (C '#FFFFFF')), [float]$tx, [float]$blockTop)
$g.DrawString($Tagline, $tagFont, (New-Object System.Drawing.SolidBrush (C '#FFC94A')), [float]($tx + 3), [float]($blockTop + $titleH + 4))

$g.Dispose()
$bmp.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()
"OK $Out"
