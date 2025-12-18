# Development version and branch handling

## Table of Contents

- [Branches](#branches)
- [Version numbers](#version-numbers)
- [How to develop](#how-to-develop)

## Branches

Versioning policy of JUDO NG modules are based on GitFlow: https://www.atlassian.com/git/tutorials/comparing-workflows/gitflow-workflow.

Branches:

* **develop**: development branch contains latest development sources of the last active version
* **feature/JNG-NUMBER_short_summary**: feature branches are based on **develop** and contains sources of new features that will be included in last active version
* **(release/)1_0_beta1**: release branches of 1.0-beta1 (release/ prefix is still reserved for CI)
* **bugfix/JNG-NUMBER_short_summary**, **support/JNG-NUMBER_short_summary**: bugfix and support branches are based on release branches and must be applied to release and development branches of newer versions too
* **master**: contains latest released sources of the last active version

### GitFlow Branch Diagram

```mermaid
gitGraph
    commit id: "init"
    branch develop
    checkout develop
    commit id: "dev-1"
    branch feature/JNG-1
    commit id: "feat1-1"
    commit id: "feat1-2"
    checkout develop
    branch feature/JNG-2
    commit id: "feat2-1"
    checkout develop
    merge feature/JNG-2
    merge feature/JNG-1
    commit id: "dev-2"
    branch feature/JNG-3
    commit id: "feat3-1"
    checkout develop
    merge feature/JNG-3
    branch release/1.0-beta1
    commit id: "rel1-1"
    branch bugfix/JNG-4
    commit id: "bug4-1"
    checkout release/1.0-beta1
    merge bugfix/JNG-4
    checkout develop
    merge release/1.0-beta1
    checkout main
    merge release/1.0-beta1 tag: "v1.0-beta1"
    checkout develop
    commit id: "dev-3"
    branch release/1.0-beta2
    commit id: "rel2-1"
    branch support/JNG-5
    commit id: "sup5-1"
    checkout release/1.0-beta2
    merge support/JNG-5
    checkout develop
    merge release/1.0-beta2
    checkout main
    merge release/1.0-beta2 tag: "v1.0-beta2"
    branch hotfix/JNG-6
    commit id: "hot6-1"
    checkout main
    merge hotfix/JNG-6 tag: "v1.0-beta2.1"
    checkout develop
    merge hotfix/JNG-6
```

## Version numbers

Version numbers are increased using semantic versioning:

* do not change version numbers on starting feature/ branches
* 2nd number in version of **develop** branch is increased when a release branch started
* do not change version numbers on bugfix/ branches - that are applied on release branches during testing before releasing it (merging to master)
* 3rd number in version of support/ branches is increased when started - it is used to support a previous release including new (minor) changes; support/ branches are merged back to release branch when update is released (without merging changes to master)
* 4th number in version of hotfix/ branches is increased when started (that are applied on both release and master branches)

### Github action flows

#### build.yml

```mermaid
flowchart TD
    A[/"**when**<br/>push on **develop** branch<br/>or<br/>pull request on **develop**, **master**,<br/>**increment/\***, **release/\*** branch"/]
    A --> B{Commit or Pull request's<br/>base branch?}
    B -->|master, release/*| C[set **version**<br/>from project **pom.xml**<br/>version without '-SNAPSHOT']
    B -->|develop, increment/*| D[set version<br/>**major.minor.qualifier.date_commitId_branchName**<br/>from project **pom.xml**<br/>version without '-SNAPSHOT']
    C --> E[build and deploy to nexus]
    D --> E
    E --> F[create git tag **v&lt;version&gt;**]
    F --> G{Pull request or commit<br/>base branch?}
    G -->|increment/*, release/*| H[create tag **merge-pr/&lt;version&gt;**]
    H --> I[/"**trigger merge-pr-tagged.yml**"/]
    G --> J{Pull request's or commit<br/>base branch?}
    J -->|develop| K[build change log]
    K --> L[create **github release**<br/>prerelease with change log]
    L --> M([end])
    I --> M
    J -->|other| M
```

#### merge-pr-tagged.yml

```mermaid
flowchart TD
    A[/"**when**<br/>push on **merge-pr/\*** tag"/]
    A --> B[get &lt;version&gt; from tag name]
    B --> C{check &lt;version&gt; format}
    C -->|major.minor.qualifier| D[merge pull request to **master**]
    D --> E[/"**trigger create-release-on-master.yml**"/]
    C -->|other| F[squash pull request to **develop**]
    F --> G[/"**trigger build.yml**"/]
    E --> H[delete tag **merge-pr/&lt;version&gt;**]
    G --> H
    H --> I([end])
```

#### create-release-on-master.yml

```mermaid
flowchart TD
    A[/"**when**<br/>push on **master** branch"/]
    A --> B[get &lt;version&gt; from tag name]
    B --> C[build change log]
    C --> D[create **github release**<br/>last with change log]
    D --> E([end])
```

#### release.yml

```mermaid
flowchart TD
    A[/"**when**<br/>manually triggered with **given version**<br/>which is **'auto'** or any other<br/>in **major.minor.qualifier** form"/]
    A --> B{given version is}
    B -->|'auto'| C[set **release version**<br/>from project **pom.xml**<br/>version without '-SNAPSHOT']
    B -->|other| D[set **release version**<br/>to given **version**]
    C --> E[set **next version** to<br/>**release version**'s qualifier + 1]
    D --> E
    E --> F[create pull request on **master**<br/>with **release version**]
    F --> G[/"**trigger build.yml**"/]
    G --> H[create pull request on **develop**<br/>with **next version**]
    H --> I[/"**trigger build.yml**"/]
    I --> J([end])
```

## How to develop

For issue tracking we are using [JIRA](https://blackbelt.atlassian.net/jira/dashboards). Golden rule:

> **IMPORTANT: There is no commit without ticket number**

So for pull request or commit `JNG-xxx` have to be presented in the commit.
