# Developing a binding with Docker

**Fork-only:** This guide is for agentic development in `pgfeller/openhab-addons`.
Do not include it or its commits in pull requests to `openhab/openhab-addons`.

This guide uses a separate openHAB container on Windows with Docker Desktop and PowerShell.
It builds the Astro binding as an example, installs the resulting bundle, and attaches a Java debugger.
Substitute your binding's artifact ID and Java package throughout.

## Safety and compatibility

- The container is a separate openHAB installation, not a copy of the productive installation.
  Do not mount production directories, restore its backup, reuse its credentials, or connect production controllers.
- Docker's default bridge network is **not** an isolation boundary from your home network or cloud services.
  Discovery and outbound connections can still reach real devices, and commands can change them.
  Use simulators or dedicated test devices and credentials; enforce network restrictions separately where needed.
- Bind the UI and debugger to loopback only. JDWP has no authentication and permits arbitrary code execution.
  Other containers on the same Docker network can also reach the debugger; use only a trusted Docker environment.
  Do not expose it to a network, and disable it when not needed.
- This checkout targets Java 21 and openHAB `5.3.0-SNAPSHOT` (see the root `pom.xml`).
  The example uses `openhab/openhab:5.3.0`; choose a runtime matching the checkout's core version and API.
  A snapshot built against a newer core may not work with the released image even within the same version line.
  For exact reproducibility, use an appropriate versioned image or image digest, not a moving `snapshot` tag.

## Prerequisites

Install Docker Desktop with Linux containers, a Java 21 JDK, and an IDE with Java remote debugging support.
The repository includes a Maven wrapper; its first run and the image pull require network access.
Run the following from the repository root in PowerShell, replacing `JAVA_HOME` with your JDK path:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.10.7-hotspot'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
java -version
.\mvnw.cmd -version
docker version
```

Verify that both Java and Maven use Java 21 and that the Docker server is running.
Check that host ports `18080` and `15005` are free, or replace the host-side port numbers below consistently.

## Start the separate test installation

Use distinct named volumes for the test instance. These persist across container removal and are not shared with production.
The following command creates a new container named `openhab-binding-dev`; choose another name and volume names if they already exist.

```powershell
docker run -d --name openhab-binding-dev `
  -p 127.0.0.1:18080:8080 `
  -p 127.0.0.1:15005:5005 `
  -v openhab-binding-dev-conf:/openhab/conf `
  -v openhab-binding-dev-userdata:/openhab/userdata `
  -v openhab-binding-dev-addons:/openhab/addons `
  -e "EXTRA_JAVA_OPTS=-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005" `
  openhab/openhab:5.3.0
docker logs -f openhab-binding-dev
```

Wait for startup, then open <http://localhost:18080> and complete the initial setup with test-only configuration.
Press Ctrl+C to stop following logs; this does not stop the container.
`suspend=n` allows startup without the debugger; attach before triggering the code under investigation.
For startup code, set `suspend=y` when creating the container, attach first, and then resume the VM.
To run without debugging, omit the debugger port and `EXTRA_JAVA_OPTS` when creating the container.

## Build and deploy

From the repository root:

```powershell
.\mvnw.cmd clean install -pl :org.openhab.binding.astro
if ($LASTEXITCODE -ne 0) { throw 'Binding build failed' }
$jars = @(Get-ChildItem 'bundles\org.openhab.binding.astro\target' -Filter 'org.openhab.binding.astro-*.jar' |
    Where-Object { $_.Name -notmatch '-(sources|javadoc|tests)\.jar$' })
if ($jars.Count -ne 1) { throw "Expected one binding JAR; found $($jars.Count)" }
docker cp $jars[0].FullName openhab-binding-dev:/openhab/addons/astro.jar.tmp
if ($LASTEXITCODE -ne 0) { throw 'Copy into container failed' }
docker exec openhab-binding-dev mv /openhab/addons/astro.jar.tmp /openhab/addons/org.openhab.binding.astro.jar
if ($LASTEXITCODE -ne 0) { throw 'Deploy into addons failed' }
```

The temporary file has a non-JAR extension, and the final rename is within the same volume so the scanner does not read a partially copied JAR.
Do not install the same binding from the UI or `addons.cfg` as well: uninstall that copy first and wait for removal.
The add-on folder scanner installs the bundle without restarting openHAB.
Rebuild and repeat the copy to update it; allow time for the scanner to process the change.
Avoid leaving older copies under different filenames in the add-ons folder.

Some bindings need additional runtime features or libraries.
For these, install the required feature in the test instance, or build a KAR as described in the [repository build instructions](README.md#command-line-build).
A JAR alone does not install its feature dependencies.
Keep the test instance's dependencies compatible with the selected runtime.

## Inspect and debug

Open the console without publishing its SSH port:

```powershell
docker exec -it -e EXTRA_JAVA_OPTS= openhab-binding-dev /openhab/runtime/bin/client
```

At the password prompt use the test instance's console password (initial default: `habopen`).
Clearing `EXTRA_JAVA_OPTS` for the console client prevents its separate JVM from trying to bind the debugger port already used by openHAB.
In the openHAB console:

```text
bundle:list -s | grep org.openhab.binding.astro
log:set DEBUG org.openhab.binding.astro
log:tail
```

Confirm that the intended bundle is `Active` and only one copy exists.
If it is not active, use `bundle:diag <ID>` and inspect the logs for missing imports or incompatible dependencies.
Ctrl+C stops `log:tail`; `logout` exits the console. Logging configuration persists in the test userdata.

In the IDE, open the same source checkout used for the build and create a **Remote Java Application** / **Attach to Java** configuration:
host `localhost`, port `15005`, socket attach.
Set a breakpoint in the binding and trigger it using the test instance.
For lifecycle breakpoints, attach before deploying or restart the binding from the console using `bundle:restart <ID>`.
After changing source, rebuild and redeploy; debugger hot replacement has JVM limitations and is not a substitute for deploying the new bundle.

## Stop and troubleshoot

```powershell
docker stop openhab-binding-dev
docker start openhab-binding-dev
docker logs --tail 100 openhab-binding-dev
```

Stopping preserves the named volumes. To remove only this test container, run `docker rm -f openhab-binding-dev`.
Remove its three specifically named volumes with `docker volume rm` only if you intend to permanently delete the test configuration, userdata, and deployed add-ons.
Do not use a system-wide Docker prune.

- If the UI or debugger is unreachable, check `docker ps`, startup logs, the host port mappings, and local port conflicts.
- If a breakpoint is unbound or never hit, verify the attached port, active bundle, matching source/build, and the event that executes the code.
- File logs are under `/openhab/userdata/logs`; use the UI log viewer or the console's `log:tail` if `docker logs` does not contain application logs.
- Docker Desktop networking can prevent multicast discovery or access to USB/serial hardware.
  Prefer a simulator or explicit test-device address; a separate Linux test host or VM and additional device/network configuration may be needed for those protocols.
  Publishing UI and debug ports does not make multicast discovery work.
- If a newer build fails to resolve against the image, select a compatible openHAB runtime and dependencies rather than assuming all versions are interchangeable.

See the official [Docker installation guide](https://www.openhab.org/docs/installation/docker.html),
[bundle management guide](https://www.openhab.org/docs/administration/bundles.html), and
[logging guide](https://www.openhab.org/docs/administration/logging.html).
