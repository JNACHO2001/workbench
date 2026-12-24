#!/bin/sh

case "$(uname -s)" in
  Darwin)
    url="https://api.adoptium.net/v3/binary/latest/25/ga/mac/x64/jre/hotspot/normal/eclipse"
    ;;
  Linux*)
    url="https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jre/hotspot/normal/eclipse"
    ;;
  *)
    echo "Unknown system: $(uname)"
    exit 1
    ;;
esac

curl --insecure -L "${url}" -o jre.tar.gz

rm -Rf jre
mkdir jre

tar xf jre.tar.gz --strip-components=1 --directory jre
