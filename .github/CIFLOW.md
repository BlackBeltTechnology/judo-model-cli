# Development Version and Branch Handling

This document describes the branching strategy, versioning policy, and CI/CD workflows used for the JUDO Model CLI project. The workflow is based on [GitFlow](https://www.atlassian.com/git/tutorials/comparing-workflows/gitflow-workflow).

## Branches

The repository uses a GitFlow-based branching model where development happens on `develop`, releases are cut into release branches, and `master` always reflects the latest released version.

| Branch Pattern | Base Branch | Purpose |
|---|---|---|
| `develop` | — | Main development branch; contains the latest in-progress sources |
| `feature/JNG-<NUMBER>_<summary>` | `develop` | New feature work tied to a JIRA ticket |
| `release/<version>` (e.g. `1.0-beta1`) | `develop` | Stabilization branch for an upcoming release |
| `bugfix/JNG-<NUMBER>_<summary>` | release branch | Bug fixes applied during release testing |
| `support/JNG-<NUMBER>_<summary>` | release branch | Minor changes for a previous release; merged back into the release branch |
| `hotfix/JNG-<NUMBER>_<summary>` | `master` | Urgent fixes applied to both `master` and release branches |
| `master` | — | Latest released sources |

### Branch Lifecycle

```mermaid
graph LR
    subgraph Main Branches
        M[master]
        D[develop]
    end

    subgraph Short-lived Branches
        F[feature/JNG-*]
        R[release/*]
        BF[bugfix/JNG-*]
        S[support/JNG-*]
        HF[hotfix/JNG-*]
    end

    D -->|branch off| F
    F -->|merge back| D
    D -->|cut release| R
    R -->|merge to| M
    R -->|merge back| D
    R -->|branch off| BF
    BF -->|merge back| R
    R -->|branch off| S
    S -->|merge back| R
    M -->|branch off| HF
    HF -->|merge to| M
    HF -->|cherry-pick to| D
```

## Version Numbers

Versioning follows semantic versioning with these rules:

| Event | Version Change | Example |
|---|---|---|
| Start a **feature** branch | No change | Inherits `develop` version |
| Cut a **release** branch | Bump 2nd number on `develop` | `1.1.0-SNAPSHOT` → `1.2.0-SNAPSHOT` |
| Start a **bugfix** branch | No change | Inherits release branch version |
| Start a **support** branch | Bump 3rd number | `1.0.0` → `1.0.1` |
| Start a **hotfix** branch | Bump 4th number | `1.0.0` → `1.0.0.1` |

## GitHub Actions Workflows

The CI/CD pipeline is composed of several GitHub Actions workflows that trigger each other via tags and branch events.

### Workflow Overview

```mermaid
flowchart TD
    subgraph Triggers
        PUSH_DEV[Push to develop]
        PR[PR to develop / master / release]
        MANUAL[Manual dispatch]
        PUSH_MASTER[Push to master]
        TAG_MERGE[Tag merge-pr/*]
    end

    BUILD[build.yml]
    MERGE[merge-pr-tagged.yml]
    RELEASE_MASTER[create-release-on-master.yml]
    RELEASE[release.yml]

    PUSH_DEV --> BUILD
    PR --> BUILD
    MANUAL --> RELEASE
    PUSH_MASTER --> RELEASE_MASTER
    TAG_MERGE --> MERGE

    BUILD -->|"creates merge-pr/ tag<br/>(for release/increment branches)"| MERGE
    MERGE -->|"merges to master<br/>(release version)"| RELEASE_MASTER
    MERGE -->|"squashes to develop<br/>(non-release version)"| BUILD
    RELEASE -->|"creates PRs to master & develop"| BUILD
```

### build.yml — Build, Test, and Deploy

This is the primary CI workflow, triggered on pushes to `develop` and PRs to `develop`, `master`, `increment/*`, and `release/*`.

```mermaid
flowchart LR
    START([Push / PR]) --> BRANCH{Branch type?}
    BRANCH -->|master, release/*| RELEASE_VER[Version from pom.xml<br/>without -SNAPSHOT]
    BRANCH -->|develop, increment/*| SNAP_VER[Version: major.minor.qual<br/>.date_commitId_branch]
    RELEASE_VER --> BUILD_DEPLOY[Build & deploy to Nexus]
    SNAP_VER --> BUILD_DEPLOY
    BUILD_DEPLOY --> TAG[Create git tag v&lt;version&gt;]
    TAG --> IS_RELEASE{increment/* or release/*?}
    IS_RELEASE -->|Yes| MERGE_TAG[Create merge-pr/&lt;version&gt; tag]
    MERGE_TAG --> TRIGGER_MERGE([Triggers merge-pr-tagged.yml])
    IS_RELEASE -->|No| IS_DEV{develop?}
    IS_DEV -->|Yes| CHANGELOG[Build changelog]
    CHANGELOG --> GH_RELEASE[Create GitHub pre-release]
```

### merge-pr-tagged.yml — Merge or Squash PRs

Triggered when a `merge-pr/*` tag is pushed. Decides whether to merge to `master` (release version) or squash to `develop` (non-release).

```mermaid
flowchart LR
    START([merge-pr/* tag pushed]) --> FORMAT{Version format?}
    FORMAT -->|major.minor.qualifier| MERGE_MASTER[Merge PR to master]
    MERGE_MASTER --> TRIGGER_RELEASE([Triggers create-release-on-master.yml])
    FORMAT -->|other| SQUASH_DEV[Squash PR to develop]
    SQUASH_DEV --> TRIGGER_BUILD([Triggers build.yml])
    FORMAT --> DELETE_TAG[Delete merge-pr/ tag]
```

### create-release-on-master.yml — Create GitHub Release

Triggered on push to `master`. Builds a changelog and creates a GitHub release marked as the latest.

### release.yml — Manual Release Process

Manually triggered with an optional version input. Creates two pull requests: one targeting `master` with the release version, and one targeting `develop` with the next incremented version.

```mermaid
flowchart LR
    START([Manual trigger]) --> VERSION{Given version?}
    VERSION -->|auto| FROM_POM[Read version from pom.xml]
    VERSION -->|explicit| USE_GIVEN[Use given version]
    FROM_POM --> NEXT[Calculate next version<br/>qualifier + 1]
    USE_GIVEN --> NEXT
    NEXT --> PR_MASTER[Create PR to master<br/>with release version]
    NEXT --> PR_DEV[Create PR to develop<br/>with next version]
    PR_MASTER --> BUILD_1([Triggers build.yml])
    PR_DEV --> BUILD_2([Triggers build.yml])
```

## Development Rules

> **Important:** There is no commit without a ticket number. Every pull request and commit must reference a JIRA ticket in the format `JNG-xxx`.

Issue tracking: [JIRA Dashboard](https://blackbelt.atlassian.net/jira/dashboards)
