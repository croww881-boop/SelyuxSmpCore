@echo off
where mvn >nul 2>nul || (echo Maven belum terpasang. Pasang JDK 21 + Maven dulu. & pause & exit /b 1)
call mvn -B clean package
if exist target\selyuxsmpcore.jar (echo. & echo BERHASIL: target\selyuxsmpcore.jar) else (echo GAGAL - kirim log di atas ke Claude)
pause
