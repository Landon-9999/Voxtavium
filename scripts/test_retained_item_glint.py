from pathlib import Path
import os
import subprocess

root = Path(__file__).resolve().parents[1]
cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches/modules-2/files-2.1/org.lwjgl'
version = os.environ.get('GLINT_TEST_LWJGL_VERSION', '3.3.6')
jars = []
for module in ('lwjgl', 'lwjgl-opengl', 'lwjgl-glfw'):
    for suffix in ('', '-natives-linux'):
        matches = list((cache / module / version).glob(f'*/{module}-{version}{suffix}.jar'))
        if len(matches) != 1:
            raise SystemExit(f'Expected one cached {module}-{version}{suffix}.jar; found {len(matches)}')
        jars.append(str(matches[0]))
classpath = os.pathsep.join(jars)
output = root / 'build/reviews/retained-glint/classes'
output.mkdir(parents=True, exist_ok=True)
java_home = Path(os.environ.get('JAVA_HOME', '/usr/lib/jvm/java-21-openjdk'))
sources = [root / 'forge122/src/main/java/org/taumc/celeritas/impl/render/terrain/RetainedItemGlint.java',
           root / 'forge122/src/main/java/org/taumc/celeritas/core/rfb/state/BatchGlState.java',
           root / 'forge122/src/test/java/org/taumc/celeritas/impl/render/terrain/RetainedItemGlintTest.java']
subprocess.run([str(java_home / 'bin/javac'), '-cp', classpath, '-d', str(output), *map(str, sources)], check=True)
subprocess.run([str(java_home / 'bin/java'), '-cp', str(output) + os.pathsep + classpath,
                'org.taumc.celeritas.impl.render.terrain.RetainedItemGlintTest'],
               env=dict(os.environ, LIBGL_ALWAYS_SOFTWARE='1', EGL_PLATFORM='surfaceless'), check=True)
