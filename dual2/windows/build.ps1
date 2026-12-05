$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
    cargo build --locked
    if ($LASTEXITCODE) { throw 'Windows build failed' }
    $target = if ($env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR } else { 'target' }
    $exe = Join-Path $target 'debug\dual2-blade.exe'
    foreach ($suite in 'shell','bridge','isolation') {
        python "test_$suite.py" $exe --receipt "my-$suite-result.json"
        if ($LASTEXITCODE) { throw "$suite checks failed" }
    }
} finally { Pop-Location }
