@echo off
setlocal
pushd "%~dp0"
if not exist "dual2-blade.exe" (
  echo Extract the Windows x64 ZIP, then open Run Tests.cmd in the folder containing dual2-blade.exe.
  goto :fail
)
python --version >nul 2>&1
if errorlevel 1 (
  echo Python 3.9 or newer is required to run these tests. You can open dual2-blade.exe without Python.
  goto :fail
)
for %%T in (shell bridge isolation) do (
  echo Running %%T checks...
  python "test_%%T.py" ".\dual2-blade.exe" --receipt "my-%%T-result.json"
  if errorlevel 1 goto :fail
)
echo PASS - all three checks completed.
if /i not "%~1"=="--unattended" pause
popd
exit /b 0
:fail
echo Test run stopped. See the message above.
if /i not "%~1"=="--unattended" pause
popd
exit /b 1
