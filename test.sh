#!/bin/sh
# Runs the core tests, which also check the whole problem bank, and prints their report.
cd "$(dirname "$0")"; export JAVA_HOME="${JAVA_HOME:-$HOME/Android/jdk-21}"
./gradlew -q :core:test --offline --rerun-tasks >/tmp/crux-test.log 2>&1; rc=$?
python3 - <<'P'
import glob,xml.etree.ElementTree as E
for f in glob.glob('core/build/test-results/test/*.xml'):
    r=E.parse(f).getroot()
    print(r.get('tests'),'tests',r.get('failures'),'failed'); print(r.findtext('system-out').strip()[:9000])
    for m in sorted({(c.get('name')+': '+x.get('message','')[:300]) for c in r.iter('testcase') for x in c.iter('failure')})[:12]: print('FAIL',m)
P
exit $rc
