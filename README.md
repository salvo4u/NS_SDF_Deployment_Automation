# NS SDF Deployment Automation

Automation utilities for validating and deploying **NetSuite SuiteCloud Development Framework (SDF)** projects.

This project is built around a simple CI/CD workflow:

- detect changed files from Git
- group them by SDF project folder
- generate a minimal `deploy.xml` for each affected project
- validate or deploy only the impacted folders through the **NetSuite SDF CLI**

It is designed for Jenkins-style environments, but the scripts can also be adapted for local or other CI runners.

---

## What this project does

The repository provides two main execution paths:

- **Validation** via `build/validate.sh`
- **Deployment** via `build/deploy.sh`

When `DEPLOY_ALL=NO`, the automation performs an **incremental deployment flow**:

1. Reads changed files from Git.
2. Compiles and runs Java helpers:
   - `DD.java`
   - `ObjectFileDOMParser.java`
3. Builds a `folders.txt` file containing only impacted SDF project folders.
4. Generates a project-specific `deploy.xml` inside each impacted folder.
5. Runs SDF CLI `validate` or `deploy` only for those folders.

When `DEPLOY_ALL=YES`, validation can process all top-level project folders (excluding `build`).

---

## Repository structure

```text
.
├── build/
│   ├── deploy.sh          # Incremental/full deployment entrypoint
│   ├── validate.sh        # Incremental/full validation entrypoint
│   └── sdfcli.sh          # Wrapper around the NetSuite SDF CLI JAR
├── DD.java                # Generates affected folder list + deploy.xml files
├── ObjectFileDOMParser.java # Resolves script file dependencies from XML objects
├── deploy.xml             # Sample root deploy definition
├── sortorder.txt          # Object ordering rules for generated deploy.xml
└── DemoProject/
    ├── deploy.xml         # Example project deploy.xml
    ├── manifest.xml       # Example SDF manifest
    └── .project           # Project metadata
```

---

## How it works

### 1) Git change detection

For incremental runs, the scripts compare branches/commits and write results to `changes.txt`.

- `deploy.sh` uses:
  ```bash
  git diff --name-only HEAD^ > changes.txt
  ```
- `validate.sh`:
  - checks out the target branch
  - merges the source branch with `--no-commit --no-ff`
  - fails if merge conflicts are found
  - writes changed paths into `changes.txt`

### 2) Java-based folder and dependency analysis

`DD.java` reads `changes.txt` and identifies which SDF folders need processing.

It classifies files into:

- **Object files** (`.xml`, excluding `manifest.xml`, `deploy.xml`, `attr.xml`, scripts, jars, etc.)
- **Script/static files** (`.js`, `.html`)

For `customscript` XML objects, `ObjectFileDOMParser.java` parses the XML and extracts:

- primary `<scriptfile>`
- any library `<scriptfile>` references under `//library/scriptfile`

Those file dependencies are added to the generated deploy package automatically.

### 3) deploy.xml generation

For each impacted folder, `DD.java` creates a `deploy.xml` containing:

- `AccountConfiguration/*`
- changed File Cabinet assets
- changed object XML files
- a required placeholder object path: `~/Objects/dummy/*`

Object entries are ordered using `sortorder.txt`, which helps preserve a stable deployment sequence for NetSuite object types such as:

- `customrole`
- `customlist`
- `customrecord`
- `custbody`
- `custcol`
- `customscript`
- `customworkflow`
- and a fallback bucket `allothersss`

### 4) Validation or deployment

After `folders.txt` is generated, the shell scripts iterate through each folder and run the SDF CLI:

- validation:
  ```bash
  /bin/bash ${WORKSPACE}/build/sdfcli.sh validate -p ../$line -authid anshulguptaxyz -server
  ```
- deployment:
  ```bash
  echo Yes | /bin/bash ${WORKSPACE}/build/sdfcli.sh deploy -p ../$line -sw -authid anshulguptaxyz
  ```

---

## Prerequisites

### Java

`build/sdfcli.sh` enforces **Java 11**.

```bash
supported_java_version=11
```

If Java 11 is not installed, the wrapper exits with an error.

### NetSuite SDF CLI JAR

The wrapper expects the following file in `build/`:

```text
cli-2020.2.0.jar
```

If the file is missing, the wrapper exits with:

> The JAR file could not be found. Download the JAR file from the Help Center into the same directory where the SDF CLI script is stored.

### Credentials / environment variables

The scripts expect NetSuite and CI environment variables to be available, including:

- `WORKSPACE`
- `DEPLOY_ALL`
- `NS_TOKENID`
- `NS_TOKENSECRET`
- `NS_ACCOUNT`
- `ghprbSourceBranch`
- `ghprbTargetBranch`

Some older username/password and role-based commands remain in comments, but the active flow uses token-based authentication.

---

## Authentication flow

Both `validate.sh` and `deploy.sh` use the wrapper to manage saved authentication:

```bash
/bin/bash ${WORKSPACE}/build/sdfcli.sh manageauth -list
/bin/bash ${WORKSPACE}/build/sdfcli.sh authenticate -savetoken \
  -tokenid $NS_TOKENID \
  -tokensecret $NS_TOKENSECRET \
  -account $NS_ACCOUNT \
  -authid anshulguptaxyz
```

This stores a reusable auth profile under the hard-coded auth ID:

```text
anshulguptaxyz
```

---

## Running the automation

### Validate changed projects only

```bash
export DEPLOY_ALL=NO
export WORKSPACE=/path/to/workspace
export NS_ACCOUNT=<netsuite_account>
export NS_TOKENID=<token_id>
export NS_TOKENSECRET=<token_secret>
export ghprbSourceBranch=<source_branch>
export ghprbTargetBranch=<target_branch>

/bin/bash build/validate.sh
```

### Deploy changed projects only

```bash
export DEPLOY_ALL=NO
export WORKSPACE=/path/to/workspace
export NS_ACCOUNT=<netsuite_account>
export NS_TOKENID=<token_id>
export NS_TOKENSECRET=<token_secret>
export ghprbSourceBranch=<source_branch>
export ghprbTargetBranch=<target_branch>

/bin/bash build/deploy.sh
```

### Validate all project folders

```bash
export DEPLOY_ALL=YES
export WORKSPACE=/path/to/workspace
/bin/bash build/validate.sh
```

> Note: `deploy.sh` contains incremental-folder generation logic when `DEPLOY_ALL=NO`. For a full deployment flow, make sure `folders.txt` is created appropriately before running deployment.

---

## Key generated files

### `changes.txt`
List of changed files detected from Git.

### `folders.txt`
List of top-level project folders to validate or deploy.

Example:

```text
DemoProject
AnotherProject
```

### Generated `<project>/deploy.xml`
A minimal deployment descriptor generated for each impacted project folder.

---

## Example SDF project contents

The included `DemoProject/manifest.xml` shows a standard SDF account customization project with:

- project type `ACCOUNTCUSTOMIZATION`
- feature dependencies
- object dependencies
- File Cabinet script dependencies under `/SuiteScripts/...`

This repository’s Java helper logic is especially useful for projects containing:

- `customscript` objects
- script libraries
- File Cabinet dependencies that must accompany object deployments

---

## Limitations and assumptions

A few implementation details are worth knowing before adoption:

1. **Hard-coded auth ID**
   - `anshulguptaxyz` is embedded in both shell scripts.
   - This should ideally be configurable.

2. **Specific CI variables**
   - The scripts assume Jenkins-style variables such as `ghprbSourceBranch` and `ghprbTargetBranch`.

3. **Java compilation during runtime**
   - `javac ObjectFileDOMParser.java`
   - `javac DD.java`
   - This assumes a JDK is available in the execution environment.

4. **Potential Git side effects**
   - `validate.sh` performs checkout and merge operations in the working tree.
   - Run in an isolated CI workspace.

5. **CLI JAR not included**
   - `cli-2020.2.0.jar` must be supplied separately.

6. **Selective object filtering is rule-based**
   - Filtering relies on file extensions and filename patterns.
   - New NetSuite object/file types may require code updates.

7. **Dummy object path requirement**
   - The generator always adds `~/Objects/dummy/*` and creates `Objects/dummy/`.
   - This appears to satisfy SDF object path expectations in generated packages.

---

## Suggested improvements

Recommended enhancements before production use:

- externalize auth ID and CLI path into environment variables
- add a proper build file for Java compilation
- add logging and exit-code handling around generated folder processing
- support configurable Git diff ranges
- package the Java helper classes into a reusable JAR
- add tests for dependency parsing and deploy.xml generation
- document Jenkins pipeline integration explicitly

---

## Troubleshooting

### “Java Runtime Environment is not installed…”
Install Java 11.

### “Your Java version is not compatible with SDF CLI”
Use Java 11 specifically.

### “The JAR file could not be found”
Place `cli-2020.2.0.jar` in the `build/` directory.

### Validation fails with merge conflicts
`validate.sh` stops intentionally if source and target branches conflict. Resolve the conflict before rerunning validation.

### No folders processed
Check:

- whether `changes.txt` was generated correctly
- whether changed files belong to valid top-level SDF project folders
- whether filtered files were excluded by the Java logic

### Script dependency missing
If a `customscript` XML references a `scriptfile` that does not exist in `FileCabinet/`, `ObjectFileDOMParser.java` returns `null`, and the dependent files are not added.

---

## License

No license file is included in this repository. Add one if you plan to share or redistribute the project.
