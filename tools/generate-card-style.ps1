$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$assetRoot = Join-Path $PSScriptRoot '../src/main/resources/assets/tobattle'
$textureRoot = Join-Path $assetRoot 'textures/gui/card'
New-Item -ItemType Directory -Force -Path $textureRoot | Out-Null

# A supersampled overlay: the white rim is painted over the full-card artwork.
$scale = 3
function RoundedDistance([double]$x, [double]$y, [double]$inset) {
    $radius = 8 - $inset
    $dx = [Math]::Max([Math]::Abs($x - 72) - (72 - $inset - $radius), 0.0)
    $dy = [Math]::Max([Math]::Abs($y - 100) - (100 - $inset - $radius), 0.0)
    return [Math]::Sqrt($dx * $dx + $dy * $dy) - $radius
}
foreach ($foil in @($false, $true)) {
$overlay = [System.Drawing.Bitmap]::new(144 * $scale, 200 * $scale)
for ($py = 0; $py -lt $overlay.Height; $py++) {
    $y = ($py + 0.5) / $scale
    for ($px = 0; $px -lt $overlay.Width; $px++) {
        $x = ($px + 0.5) / $scale
        if ((RoundedDistance $x $y 0) -gt 0) { continue }
        if ((RoundedDistance $x $y 2) -gt 0) {
            $color = [System.Drawing.Color]::White
        } elseif ($foil) {
            $color = [System.Drawing.Color]::Transparent
        } else {
            $bottom = [Math]::Clamp(($y - 78) / 94, 0.0, 1.0)
            $bottom = $bottom * $bottom * (3 - 2 * $bottom)
            $top = [Math]::Clamp((48 - $y) / 48, 0.0, 1.0)
            $alpha = [int][Math]::Round([Math]::Max(205 * $bottom, 112 * $top))
            $color = [System.Drawing.Color]::FromArgb($alpha, 9, 14, 23)
        }
        $overlay.SetPixel($px, $py, $color)
    }
}
$filename = if ($foil) { 'card_overlay_foil.png' } else { 'card_overlay.png' }
$overlay.Save((Join-Path $textureRoot $filename), [System.Drawing.Imaging.ImageFormat]::Png)
$overlay.Dispose()
}
