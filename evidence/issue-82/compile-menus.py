import glob, subprocess
root='/home/mason/.gradle/caches/modules-2/files-2.1/'
def jars(group,artifact,version='*'): return glob.glob(root+group+'/'+artifact+'/'+version+'/*/*.jar')
compiler=jars('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.3.21')+jars('org.jetbrains.kotlin','kotlin-stdlib','2.3.21')+jars('org.jetbrains.kotlin','kotlin-script-runtime','2.3.21')+jars('org.jetbrains.kotlin','kotlin-reflect')+jars('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm')+jars('org.jetbrains','annotations')
tests=jars('org.jetbrains.kotlin','kotlin-stdlib','2.3.21')+jars('org.jetbrains.kotlin','kotlin-test','2.3.21')+jars('org.jetbrains.kotlin','kotlin-test-junit','2.3.21')+jars('junit','junit')+jars('org.hamcrest','hamcrest-core')+jars('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm')

cp=tests+glob.glob('/home/mason/.gradle/caches/8.11.1/transforms/*/transformed/*/jars/classes.jar')+glob.glob('/home/mason/.gradle/caches/modules-2/files-2.1/androidx.*/*/*/*/*.jar')+jars('org.jetbrains','annotations')+['/home/mason/.local/opt/android-sdk/platforms/android-35/android.jar']
cp += jars('com.google.guava', 'guava') + jars('com.google.guava', 'failureaccess')
plugin=jars('org.jetbrains.kotlin','kotlin-compose-compiler-plugin-embeddable','2.3.21')
import os, sys
sources = ['PlayerControls.kt', 'PlayerTransport.kt', 'PlaybackMenus.kt', 'PlaybackPreferences.kt', 'PlaybackChoices.kt']
sources = ['app/src/main/java/dev/celastrina/app/' + name for name in sources]
sources += ['app/src/androidTest/java/dev/celastrina/app/PlaybackPreferencesTest.kt', 'app/src/androidTest/java/dev/celastrina/app/Remote.kt']
result = subprocess.run(['/home/mason/.local/opt/jdk17/bin/java','-XX:TieredStopAtLevel=1','-Xmx768m','-cp',':'.join(compiler),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-Xplugin='+plugin[0],'-classpath',':'.join(cp),'-d','/tmp/choices-ui-classes'] + sources)
sys.exit(result.returncode)
