#!/usr/bin/env bash
set -e
command -v mvn >/dev/null || { echo "Pasang JDK 21 + Maven dulu"; exit 1; }
mvn -B clean package
echo "BERHASIL: target/selyuxsmpcore.jar"
