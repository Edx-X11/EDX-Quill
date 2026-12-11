package io.github.edxx11.quill.update;

/**
 * The scripts that install an update after EDX Quill has closed. They take everything as arguments (nothing is
 * pasted into their text), keep the old version until the new one is in place, put it back if anything fails,
 * and end the log with {@code done} or {@code failed: why}.
 */
final class Scripts {

    private Scripts() {
    }

    /** macOS and Linux: kind package root launcher pid restart log java */
    static final String UNIX = """
            #!/bin/sh
            # EDX Quill updater. EDX Quill writes and starts this when it closes with an update ready. Safe to delete.
            kind=$1; pkg=$2; root=$3; launcher=$4; pid=$5; restart=$6; log=$7; java=$8
            say() { printf '%s\\n' "$*" >> "$log"; }
            fail() { say "failed: $*"; exit 1; }

            # wait up to two minutes for EDX Quill to finish closing
            i=0
            while kill -0 "$pid" 2>/dev/null; do
              i=$((i + 1)); [ "$i" -gt 120 ] && fail "EDX Quill didn't close"
              sleep 1
            done
            say "EDX Quill closed; installing $(basename "$pkg")"
            [ -f "$pkg" ] || fail "the download is missing"
            new="$root.new.$$"
            old="$root.old.$$"

            # swap: move the old version aside, put the new one in, and put the old one back if that fails
            swap() {
              mv "$root" "$old" || { rm -rf "$new"; fail "couldn't move the old version aside"; }
              if mv "$1" "$root"; then rm -rf "$old" "$new"; else mv "$old" "$root"; rm -rf "$new"; fail "couldn't put the new version in place"; fi
            }

            case "$kind" in
              APPIMAGE | JAR)
                cp "$pkg" "$new" || { rm -f "$new"; fail "couldn't copy the new version next to $root"; }
                chmod 755 "$new"
                mv -f "$new" "$root" || { rm -f "$new"; fail "couldn't replace $root"; }
                ;;
              LINUX_FOLDER)
                mkdir "$new" && tar -xzf "$pkg" -C "$new" || { rm -rf "$new"; fail "couldn't unpack the download"; }
                inner=$(find "$new" -mindepth 1 -maxdepth 1 -type d | head -n 1)
                [ -x "$inner/bin/edx-quill" ] || { rm -rf "$new"; fail "the download has no bin/edx-quill"; }
                swap "$inner"
                ;;
              MAC_APPLE_SILICON | MAC_INTEL)
                mnt=$(mktemp -d "${TMPDIR:-/tmp}/edx-quill-update.XXXXXX") || fail "no temporary folder"
                hdiutil attach -nobrowse -readonly -noautoopen -quiet -mountpoint "$mnt" "$pkg" || { rmdir "$mnt"; fail "couldn't open the disk image"; }
                app=$(find "$mnt" -maxdepth 1 -name '*.app' | head -n 1)
                if [ -z "$app" ] || ! ditto "$app" "$new"; then
                  hdiutil detach -quiet "$mnt"; rm -rf "$new"; fail "couldn't copy the new app out of the disk image"
                fi
                hdiutil detach -quiet "$mnt" || hdiutil detach -force -quiet "$mnt"
                rmdir "$mnt" 2>/dev/null
                swap "$new"
                xattr -dr com.apple.quarantine "$root" 2>/dev/null
                ;;
              *) fail "can't update a $kind install by itself" ;;
            esac
            rm -f "$pkg"
            say "done"
            if [ "$restart" = 1 ]; then
              case "$kind" in
                MAC_*) open "$root" ;;
                JAR) "$java" -jar "$root" >/dev/null 2>&1 & ;;
                *) "$launcher" >/dev/null 2>&1 & ;;
              esac
            fi
            """;

    /** Windows PowerShell 5.1 and later. */
    static final String WINDOWS = """
            # EDX Quill updater. EDX Quill writes and starts this when it closes with an update ready. Safe to delete.
            param([string]$Kind, [string]$Package, [string]$Root, [string]$Launcher, [int]$WaitPid, [string]$Restart, [string]$Log, [string]$Java = 'java')
            $ErrorActionPreference = 'Stop'
            function Say([string]$m) { Add-Content -LiteralPath $Log -Value $m -Encoding UTF8 }
            function Fail([string]$m) { Say "failed: $m"; exit 1 }
            function Retry([scriptblock]$do) {
              # Windows briefly keeps files locked after a program closes (antivirus, Explorer): try for 20 seconds
              for ($i = 1; ; $i++) {
                try { & $do; return } catch { if ($i -ge 20) { throw } ; Start-Sleep -Seconds 1 }
              }
            }
            try {
              $p = Get-Process -Id $WaitPid -ErrorAction SilentlyContinue
              if ($p -and -not $p.WaitForExit(120000)) { Fail "EDX Quill didn't close" }
              Start-Sleep -Milliseconds 800
              Say "EDX Quill closed; installing $(Split-Path -Leaf $Package)"
              if (-not (Test-Path -LiteralPath $Package)) { Fail 'the download is missing' }
              switch ($Kind) {
                'WINDOWS_MSI' {
                  # per-user install, so no administrator; INSTALLDIR keeps it in the folder it's in now
                  $msiLog = "$Log.msi.txt"
                  $a = @('/i', "`"$Package`"", '/qn', '/norestart', "INSTALLDIR=`"$Root`"", '/l*', "`"$msiLog`"")
                  $m = Start-Process -FilePath 'msiexec.exe' -ArgumentList $a -Wait -PassThru
                  Say "installer finished with code $($m.ExitCode)"
                  if ($m.ExitCode -ne 0 -and $m.ExitCode -ne 3010) { Fail "the installer stopped with code $($m.ExitCode); details in $msiLog" }
                }
                'WINDOWS_PORTABLE' {
                  $parent = Split-Path -Parent $Root
                  $tmp = Join-Path $parent ('.edx-quill-update-' + $PID)
                  # .NET's own unzip: Expand-Archive in Windows PowerShell 5.1 fails on some systems
                  Add-Type -AssemblyName System.IO.Compression.FileSystem
                  [System.IO.Compression.ZipFile]::ExtractToDirectory($Package, $tmp)
                  $inner = Get-ChildItem -LiteralPath $tmp -Directory | Select-Object -First 1
                  if (-not $inner -or -not (Test-Path -LiteralPath (Join-Path $inner.FullName 'EDX Quill.exe'))) {
                    Remove-Item -LiteralPath $tmp -Recurse -Force; Fail 'the download has no EDX Quill.exe'
                  }
                  $old = "$Root.old-$PID"
                  try { Retry { Move-Item -LiteralPath $Root -Destination $old } }
                  catch { Remove-Item -LiteralPath $tmp -Recurse -Force; Fail "couldn't move the old version aside: $($_.Exception.Message)" }
                  try { Move-Item -LiteralPath $inner.FullName -Destination $Root }
                  catch { Move-Item -LiteralPath $old -Destination $Root; Remove-Item -LiteralPath $tmp -Recurse -Force; Fail "couldn't put the new version in place" }
                  Remove-Item -LiteralPath $old -Recurse -Force -ErrorAction SilentlyContinue
                  Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
                }
                'JAR' {
                  Copy-Item -LiteralPath $Package -Destination "$Root.new" -Force
                  Retry { Move-Item -LiteralPath "$Root.new" -Destination $Root -Force }
                }
                default { Fail "can't update a $Kind install by itself" }
              }
              Remove-Item -LiteralPath $Package -ErrorAction SilentlyContinue
              Say 'done'
              if ($Restart -eq '1') {
                if ($Kind -eq 'JAR') { Start-Process -FilePath $Java -ArgumentList @('-jar', "`"$Root`"") }
                else { Start-Process -FilePath $Launcher }
              }
            } catch {
              Fail $_.Exception.Message
            }
            """;
}
