@echo off
rem One UI 9 for POCO X8 Pro (klee) - o9-68 - clean install (WIPES DATA)
rem Writes to the CURRENT active slot only. Never runs set_active. Never touches
rem preloader, lk or IMEI partitions.
if "%~1"==":bg" goto bg
setlocal enabledelayedexpansion
cd /d "%~dp0"
set VER=o9-68
set MODE=clean install
set LOG=install_log.txt
set TRIES=0
:mktmp
set "TD=%TEMP%\oneui9_%RANDOM%%RANDOM%"
set /a TRIES+=1
if %TRIES% gtr 50 (echo Could not create a temporary folder in %TEMP%. & pause & exit /b 1)
mkdir "%TD%" 2>nul || goto mktmp
set "OUT=%TD%\out.txt"
set "RCF=%TD%\rc.txt"
set "PS=%%"
set LIVE=
type nul >"%LOG%" 2>nul || set "LOG=%TEMP%\install_log.txt"
call :colors
call :banner
where fastboot >nul 2>&1 || (call :bad "fastboot not found. Install Android platform-tools and add it to PATH." & pause & exit /b 1)
if not exist images\super.img if exist images\super.img.00 (
  echo   Joining super.img parts...
  set LIST=
  for /f "delims=" %%f in ('dir /b /on images\super.img.??') do if defined LIST (set LIST=!LIST!+images\%%f) else (set LIST=images\%%f)
  copy /b !LIST! images\super.img >nul || (del images\super.img & call :bad "Could not join the parts. Disk full?" & pause & exit /b 1)
)
for %%f in (apusys audio_dsp ccu connsys_bt connsys_gnss connsys_wifi dpm gpueb gz mcf_ota mcupm modem mvpu_algo pi_img scp spmfw sspm tee vcp boot init_boot_root init_boot_stock vendor_boot dtbo vbmeta vbmeta_system vbmeta_vendor super super_slot_a_meta super_adb_on) do (
  call :line "Checking files, this takes a minute: %%f"
  if not exist images\%%f.img (call :bad "images\%%f.img is missing. Download again." & pause & exit /b 1)
  set WANT=
  for /f "tokens=1" %%h in ('findstr /c:"images/%%f.img" SHA256SUMS') do set WANT=%%h
  set GOT=
  for /f "skip=1 tokens=1" %%h in ('certutil -hashfile images\%%f.img SHA256') do if not defined GOT set GOT=%%h
  if not defined WANT (call :bad "images/%%f.img is missing from SHA256SUMS. Download again." & pause & exit /b 1)
  if /i not "!GOT!"=="!WANT!" (call :bad "Checksum FAILED: %%f.img. Download again." & pause & exit /b 1)
)
call :good "Files are intact"

call :line "Waiting for the phone in bootloader (fastboot) mode..."
set PROD=
for /f "tokens=2" %%a in ('fastboot getvar product 2^>^&1 ^| findstr /b "product:"') do set PROD=%%a
if not "%PROD%"=="klee" (call :bad "This is not a POCO X8 Pro / klee. Stopped." & pause & exit /b 1)
set US=
for /f "tokens=2" %%a in ('fastboot getvar is-userspace 2^>^&1 ^| findstr /b "is-userspace:"') do set US=%%a
if not "%US%"=="no" (call :bad "The phone is not in bootloader mode. Run: fastboot reboot bootloader  and start again." & pause & exit /b 1)
set SLOT=
for /f "tokens=2" %%a in ('fastboot getvar current-slot 2^>^&1 ^| findstr /b "current-slot:"') do set SLOT=%%a
if defined SLOT set SLOT=%SLOT:_=%
if not "%SLOT%"=="a" if not "%SLOT%"=="b" (call :bad "Could not read the current slot. Stopped." & pause & exit /b 1)
call :good "Phone found: klee, slot %SLOT% (the slot will NOT be changed)"
echo.
echo   %CY%ALL DATA ON THE PHONE WILL BE ERASED%C0%
echo     You need a full backup of all partitions, and Fenrir lk + preloader installed.
echo.
echo   %CB%Install with root ^(BakaSU^)?%C0%
echo     %CC%1%C0%  Root %CG%^(recommended^)%C0%
echo     %CC%2%C0%  No root %CD%^(banking apps may work better^)%C0%
set TRIES=0
:askroot
set R=
set /p "R=%CC%  Type 1 or 2: %C0%"
if "!R!"=="1" (set IB=init_boot_root& set RT=WITH root& goto rootok)
if "!R!"=="2" (set IB=init_boot_stock& set RT=WITHOUT root& goto rootok)
set /a TRIES+=1
if !TRIES! geq 20 (echo   Cancelled. & pause & exit /b 0)
echo     Please type 1 or 2.
goto askroot
:rootok
echo.
echo   %CB%USB debugging ^(ADB^) after the install?%C0%
echo     %CC%1%C0%  Off %CG%^(recommended for daily use^)%C0%
echo     %CC%2%C0%  On %CD%^(testers and bug reports, the phone still asks before a computer can connect^)%C0%
set TRIES=0
:askadb
set R=
set /p "R=%CC%  Type 1 or 2: %C0%"
if "!R!"=="1" (set ADB=off& goto adbok)
if "!R!"=="2" (set ADB=on& goto adbok)
set /a TRIES+=1
if !TRIES! geq 20 (echo   Cancelled. & pause & exit /b 0)
echo     Please type 1 or 2.
goto askadb
:adbok
echo.
echo   Selected: %CB%%RT%, USB debugging %ADB%%C0%. %CR%ALL DATA on the phone will be erased.%C0%
set OK=
set /p "OK=%CC%  Type YES to continue: %C0%"
if not "!OK!"=="YES" (echo   Cancelled. Nothing was written. & pause & exit /b 0)
echo.
call :rule
echo   %CB%Installing.%C0% Do not unplug the cable. This takes about 5 minutes.
echo.

rem progress is weighted by size, so super moves the bar the most
set TOTAL=0
set DONE=0
for %%p in (apusys audio_dsp ccu connsys_bt connsys_gnss connsys_wifi dpm gpueb gz mcf_ota mcupm modem mvpu_algo pi_img scp spmfw sspm tee vcp boot %IB% vendor_boot dtbo vbmeta_system vbmeta_vendor vbmeta super super_slot_a_meta) do (
  call :size %%p
  set /a TOTAL+=MB
)
for %%p in (apusys audio_dsp ccu connsys_bt connsys_gnss connsys_wifi dpm gpueb gz mcf_ota mcupm modem mvpu_algo pi_img scp spmfw sspm tee vcp) do (
  call :step %%p_%SLOT% %%p "flash %%p_%SLOT% images\%%p.img" || goto fail
)
call :good "Modem and firmware"
for %%p in (boot init_boot vendor_boot dtbo) do (
  set F=%%p
  if "%%p"=="init_boot" set F=%IB%
  call :step %%p_%SLOT% !F! "flash %%p_%SLOT% images\!F!.img" || goto fail
)
call :good "Kernel and boot (%RT%)"
for %%p in (vbmeta_system vbmeta_vendor vbmeta) do (
  call :step %%p_%SLOT% %%p "flash %%p_%SLOT% images\%%p.img" || goto fail
)
call :good "Verified boot"
call :step "One UI system" super "flash super images\super.img" live || goto fail
if "%SLOT%"=="a" (
  call :step "slot A table" super_slot_a_meta "flash super images\super_slot_a_meta.img" || goto fail
)
rem two 4K blocks inside super: USB debugging starts enabled on clean data
if "%ADB%"=="on" (
  call :step "USB debugging" super_adb_on "flash super images\super_adb_on.img" || goto fail
)
call :good "One UI 9 system"
call :step "erase metadata" - "erase metadata" || goto fail
call :step "wipe userdata" - "-w" || goto fail
call :good "Old data erased"
call :step "reboot" - "reboot" || goto fail
call :good "Rebooting"
rmdir /s /q "%TD%" >nul 2>&1
echo.
call :rule
echo   %CG%All done. Welcome to One UI 9.%C0%
echo.
echo     1. The first boot takes a few minutes. You can unplug the cable.
echo     2. Finish the setup on the phone.
echo     3. Wait 3+ minutes before the first reboot.
call :rule
pause
exit /b 0

:fail
echo.
echo   %CY%Full log: %LOG%%C0%
echo   %CR%[X] FAILED: %CUR%. Do NOT reboot. Ask for help and send the log.%C0%
pause
exit /b 1

rem ---------- look and helpers ----------
:colors
set "SP=                              "
set "HS=##############################"
set "DS=.............................."
set E=
set MAJ=0
for /f "tokens=2 delims=[]" %%v in ('ver') do for /f "tokens=2" %%w in ("%%v") do for /f "delims=." %%m in ("%%w") do set MAJ=%%m
if defined NO_COLOR exit /b 0
if not defined FORCE_COLOR if %MAJ% lss 10 exit /b 0
for /f %%a in ('echo prompt $E^| cmd') do set "E=%%a"
if not defined E exit /b 0
set "C0=%E%[0m" & set "CB=%E%[1m" & set "CD=%E%[90m" & set "CR=%E%[1;31m" & set "CG=%E%[1;32m" & set "CY=%E%[1;33m" & set "CC=%E%[1;36m"
exit /b 0

:banner
echo.
call :art 39  " ####   #   #  #####    #   #  ###    #### "
call :art 75  "#    #  ##  #  #        #   #   #    #    #"
call :art 111 "#    #  # # #  ####     #   #   #     #####"
call :art 141 "#    #  #  ##  #        #   #   #         #"
call :art 177 " ####   #   #  #####     ###   ###    #### "
echo.
echo   %CB%POCO X8 Pro [klee]%C0%  %CD%%VER%, %MODE%%C0%
call :rule
exit /b 0
:art
if defined E (echo   %E%[1;38;5;%1m%~2%C0%) else (echo   %~2)
exit /b 0
:rule
echo   %CD%------------------------------------------------------%C0%
exit /b 0
:good
call :clear
echo   %CG%[OK]%C0% %~1
exit /b 0
:bad
call :clear
echo.
echo   %CR%[X] %~1%C0%
exit /b 0

rem one line that is redrawn in place (plain lines on old consoles)
:clear
if defined LIVE if defined E echo %E%[1A%E%[2K%E%[1A
set LIVE=
exit /b 0
:line
set "MSG=%~1"
:show
if not defined E if "!MSG!"=="!LAST!" exit /b 0
set "LAST=!MSG!"
call :clear
echo   !MSG!
set LIVE=1
exit /b 0
:bar
set /a PCT=AT*100/TOTAL
if %PCT% gtr 99 set PCT=99
set /a NF=PCT*30/100
set /a NE=30-NF
if defined E (set "BAR=%E%[48;5;75m!SP:~0,%NF%!%E%[48;5;238m!SP:~0,%NE%!%C0%") else set "BAR=[!HS:~0,%NF%!!DS:~0,%NE%!]"
set "MSG=!BAR! !CB!!PCT!!PS!!C0!  !CUR!!PART!"
goto show

rem size of an image in MB, rounded up (batch numbers are 32 bit, super is not)
:size
set MB=0
if "%~1"=="-" exit /b 0
set SZ=
for %%s in ("images\%~1.img") do set "SZ=%%~zs"
set "MB=!SZ:~0,-6!"
if not defined MB set MB=0
set /a MB+=1
exit /b 0

rem step label image "fastboot arguments" [live]
:step
set "CUR=%~1"
set "ARGS=%~3"
set PART=
set AT=%DONE%
call :size %2
call :bar
>>"%LOG%" echo == %~1: fastboot %~3
if "%~4"=="live" goto steplive
rem success only if fastboot really ran and returned 0 (a failed redirection must not pass)
set RC=1
if defined T_NOOUT set "OUT=%TD%\missing\out.txt"
fastboot %~3 >"%OUT%" 2>&1 && set RC=0
goto stepend
:steplive
del "%RCF%" "%OUT%" >nul 2>&1
start "" /b cmd /c call "%~nx0" :bg
:poll
if exist "%RCF%" goto polled
ping -n 2 127.0.0.1 >nul
set PT=
if exist "%OUT%" for /f "tokens=4" %%a in ('findstr /c:"Sending sparse" "%OUT%" 2^>nul ^| findstr "OKAY"') do set PT=%%a
if defined PT for /f "tokens=1,2 delims=/" %%a in ("%PT%") do set /a AT=DONE+MB*%%a/%%b
if defined PT set "PART= %PT%"
if exist "%OUT%" findstr /c:"waiting for" "%OUT%" >nul 2>&1 && set "PART= - phone lost, check the cable"
call :bar
goto poll
:polled
set RC=1
for /f "usebackq" %%a in ("%RCF%") do set RC=%%a
del "%RCF%" >nul 2>&1
:stepend
type "%OUT%" >>"%LOG%" 2>nul
if not "%RC%"=="0" (
  call :clear
  echo.
  type "%OUT%"
  exit /b 1
)
set /a DONE+=MB
exit /b 0

rem runs in a second cmd so the bar can move while fastboot works
:bg
set RC=1
fastboot %ARGS% >"%OUT%" 2>&1 && set RC=0
>"%RCF%.new" echo %RC%
move /y "%RCF%.new" "%RCF%" >nul
exit
