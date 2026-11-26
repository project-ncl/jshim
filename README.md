# jshim
A simple application to manage having different versions of a tool for PNC.

A shim is an executable that sits between the command you type and the program you run. In our case, it mostly means
creating a symlink to the correct version of the tool we want to use. We might replace the symlink with a tiny Bash script to be able to also setup any environment variables needed, and then call the actual tool.

Here's an example:
1. Add a symlink in the `shims` folder: `mvn` will now symlink to `/mnt/tools/maven/maven-3.9.9/bin/mvn`
2. Add to your shell's `PATH` the `shims` folder: `~/.locale/share/jshim/shims`
   ```bash
   $ export PATH=~/.locale/share/jshim/shims:$PATH
   ```
3. Running `mvn` will now use the mvn 3.9.9 binary
4. If later on, we want to use Mvn 3.8.8 instead: we can make the symlink `mvn` point to `/mnt/tools/maven/maven-3.8.8/bin/mvn` instead

`jshim` handles the symlinking part, as well as downloading the tools' binary versions. It has logic for specific tools, so that all the CLI binaries for an application (like Java) are symlinked properly.
In the case of Java, that means we'll have to add or adjust the shims for the CLI commands java, javac, javadoc, jps, etc.

## Customization
By default, the shim and downloaded binaries are in:
- downloaded binaries: `<jshim data path>/downloaded/<tool>/<tool>-<version>`
- shims: `<jshim data path>/shims/<tool>`

We can specify where the shims and downloaded tool versions are by using the environment variables:
- `JSHIM_DATA_PATH`: the path where the downloaded tools will be placed
- `JSHIM_SHIM_PATH`: the path where the `shims` folder will be placed

This is useful for the scenario where the data path is a volume shared between different pods, and the "shim path" is
set to the pod's local storage. This allows each pod to customize its own tool version while benefiting from
the shared volume and not having to constantly download different binary versions.

Example:
```bash
$ export JSHIM_DATA_PATH=/mnt/shared/jshim
$ export JSHIM_SHIM_PATH=/home/user/.local/share/shims
```
We'll then need to add the `JSHIM_SHIM_PATH` to our shell's path:
```bash
$ export PATH=$JSHIM_SHIM_PATH:$PATH
```

### Hooks

Further customization is available after downloading a tool version using hooks. Hooks are Groovy scripts that can be
run after downloading the tool version to customize it. An example is to set a custom `cacerts` file after a Java
download, or set a custom `settings.xml` file for Maven.

This is done by:
1. Create a `hooks` folder in the same path as the jshim.jar file
2. Inside the `hooks` folder, write a `<tool>-postdownload.groovy` file

The following variables are injected into the Groovy script:
- `TOOL_NAME`: the tool name
- `TOOL_VERSION`: the tool version
- `TOOL_HOME`: the home folder for the tool version

An example of a postdownload groovy script can be found in: `examples/hooks/maven-postdownload.groovy`

## Checksum Verification
`tool download` can verify the downloaded archive against an expected checksum:
```bash
$ java -jar cli/target/jshim.jar tool download maven@3.9.9 --checksum sha256:<hex>
```

The checksum format is `<algorithm>:<hex>`. The algorithm is case-insensitive and can be a short name (e.g. `sha1`, `sha256`, `sha512`, `md5`) or any Java `MessageDigest` name (e.g. `SHA-256`, `SHA3-256`).

If the checksum doesn't match, the download fails with a non-zero exit code. The downloaded archive is deleted, the tool version isn't extracted, and the post-download hook doesn't run.

## Custom Download URL
`tool download` can download a tool version from a custom URL instead of the tool's default repository:
```bash
$ java -jar cli/target/jshim.jar tool download java@21.0.3 --url https://example.com/jdk-21.0.3.tar.gz
```

- In this case, the version is just a label used for the folder name (`<tool>-<version>`)
- The archive type is detected from the file's contents. Supported types: zip, tar, tar.gz, tar.bz2, and tar.xz.
- Extraction uses the system `tar` and `unzip`. On Linux, tar.gz, tar.bz2 and tar.xz also need `gzip`, `bzip2` and `xz` installed.
- The archive must have one top-level folder (e.g. `jdk-21.0.3/`) - its contents are extracted into the tool version folder

Use `--url` together with `--checksum` to make sure the downloaded archive is the expected one.

## Home Environment Variable
Some tools like `java` also needs to define an environment variable (`JAVA_HOME` for `java`) to work optimally.

This is done by creating a symlinked folder inside the `shims` folder which points to the home path of the tool version.

To export those environment variables, we need to run:
```bash
$ source ~/${JSHIM_SHIM_PATH}/source-file.sh
```
in your terminal shell. The exported environment variables point to the symlinked folder, which in turns point to the specific tool version
folder.

After this, switching between `java` versions shouldn't require the user to run the `source`
command again since the home symlinked folder will be adjusted automatically. However, installing new tools will require
the user to run the `source` command again to capture the new home environment variables
to export.

## Node.js, npm and Yarn
npm and Yarn are Node.js scripts, so they need a compatible `node` on the PATH, e.g. from `jshim tool use nodejs@...`.

`nodejs` comes with its own npm. To use a different npm version, `use` the `npm` tool after `nodejs`:
```bash
$ jshim tool use nodejs@26.13.1 npm@12.2.3
```
Running `use nodejs` again switches back to its own npm. The `npm` tool also shims `npx` (if that npm version has it).

`yarn` supports both Yarn 1.x and 2.x and later. Both `yarn` and its alias `yarnpkg` get a shim.

## mx
mx needs `python3` on the PATH and `JAVA_HOME` set (see [Home Environment Variable](#home-environment-variable)).
Without `JAVA_HOME`, mx downloads its own JDK into `~/.mx`.

## Tool Folder Structure
The tool folder structure where we symlink the shims **to** has the structure:
```
<jshim data path>/downloaded/<tool>/<tool>-<version>
```

# Development
Compile:
```
$ mvn clean install
```

The CLI can be found in: `cli/target/jshim.jar` and run as:
```
$ java -jar cli/target/jshim.jar
```

The server part can be found in: `server/target/jshim-server-runner.jar` and run as:
```
$ java -jar server/target/jshim-server-runner.jar
```
You can then open the web-browser on http://localhost:8080 to interact with it

# TODO
- Add support for kotlin?
- Add more tests
