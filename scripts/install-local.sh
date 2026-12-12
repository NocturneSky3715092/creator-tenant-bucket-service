#!/usr/bin/env sh
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$ROOT"
mkdir -p .build/main .build/test
find src/main/java -name '*.java' | sort > .build/main-sources
find src/test/java -name '*.java' | sort > .build/test-sources
javac --release 17 -d .build/main @.build/main-sources
javac --release 17 -cp .build/main -d .build/test @.build/test-sources
java -cp .build/main:.build/test cc.infrai.creator.CreatorTenantServiceTest
jar --create --file .build/creator-commerce.jar --main-class cc.infrai.creator.CreatorCommerceCli -C .build/main .
