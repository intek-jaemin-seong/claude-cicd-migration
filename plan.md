# CI/CD 파이프라인 모듈화 계획

## Context

현재 각 C++ 프로젝트 저장소마다 GitHub Actions 워크플로우, 빌드 스크립트, 배포 설정이 개별적으로 구성되어 있고, self-hosted 러너(`D:\5.script\`)에 Python 배포 스크립트가 별도로 존재한다. 프로젝트가 늘어날수록 동일한 코드가 복제되며 유지보수가 어려워지는 문제가 있다.

**목표**: 하나의 공유 모듈(`cicd-shared-module`)을 만들어, 각 저장소에서 서브모듈로 추가하는 방식으로 CI/CD 파이프라인을 정형화한다.

---

## 현재 상태 요약

### 호출 흐름
```
Jira 이슈 상태 전환
  → deployment.groovy (Jira Automation)
    → GitHub Actions workflow_dispatch (각 저장소의 .yml)
      → Self-hosted Windows 러너
        → PowerShell 빌드 (MSBuild)
        → Python 배포 스크립트 (러너 로컬 경로)
          → ZIP 패키징 + S3/Synology 업로드 + Jira 업데이트
```

### 러너 로컬 스크립트 경로
- `SCRIPT_PATH` = `D:/5.script/basic_deployer_nas/main.py` → ipis-340hx-host, ipis-500g-vision 등에서 사용
- `SHELL_SCRIPT_PATH` = `D:\5.script\se-ps-deployer\main.py` → ipis-340hx-vision-oversea 등에서 사용
- `se-installer-deployer` → ipis-500i-vision 인스톨러 파이프라인에서 사용

### 프로젝트별 빌드 차이점

| 프로젝트 | VS | 솔루션 | Configuration | Output Path | /m |
|---------|-----|--------|---------------|-------------|-----|
| ipis-340hx-host | 2017 | iPis340HX.sln | "release host" | C:\intekplus\iPIS340HX\Bin | 1 |
| ipis-340hx-host (240) | 2017 | iPis340HX.sln | "release host_240" | C:\intekplus\iPIS240\Bin | 1 |
| ipis-340hx-vision-oversea | 2022 | ipis-340hx-vision-oversea.sln | "release" | x64\Release | 48 |
| ipis-500g-vision | 2022 | iPack.sln | "release" | x64\Release | 48 |
| ipis-500i-vision | 2022 | iPack.sln | "release" | x64\Release | 48 |

### Python 모듈 중복 현황

| 모듈 | basic_deployer_nas | se-ps-deployer | se-installer-deployer | 동일도 |
|------|-------------------|----------------|----------------------|-------|
| CodeAnalyzer | ✓ | - | ✓ | 100% |
| BaselineManager | ✓ | - | ✓ | 100% |
| SynologyUploader | ✓ | - | ✓ | 99% |
| ~~S3Uploader~~ | ~~✓~~ | ~~✓~~ | ~~✓~~ | ~~80%~~ (S3 미사용, 제거 대상) |
| JiraUpdater | ✓ (10열 테이블) | ✓ (8열) | ✓ (8열+wiki) | 85% |
| deployment_core | ✓ (원본) | ✓ (import) | - | - |

---

## 모듈화 설계

### 1. 공유 모듈 저장소 구조 (`cicd-shared-module`)

```
cicd-shared-module/
├── actions/                              # GitHub Composite Actions
│   ├── parse-jira-model/action.yml       # JIRA_MODEL JSON 파싱
│   ├── extract-version/action.yml        # VersionInfo.h 버전 추출
│   ├── msbuild/action.yml                # 파라미터화된 MSBuild 실행
│   └── run-deployer/action.yml           # Python 배포 스크립트 실행
│
├── workflows/                            # Reusable Workflows (org 레벨 참조용)
│   ├── reusable-build.yml                # 빌드 전용
│   └── reusable-deployment.yml           # 전체 배포
│
├── powershell/
│   └── Invoke-MSBuild.ps1               # 통합 빌드 스크립트
│
├── python/
│   ├── requirements.txt                  # requests, lizard, chardet, python-dotenv
│   └── deployer/
│       ├── __init__.py
│       ├── __main__.py                   # 진입점: python -m deployer --config cicd-config.json
│       ├── config.py                     # cicd-config.json 로더
│       ├── deployment_core.py            # 통합 오케스트레이션 (basic_deployer_nas 기반)
│       ├── code_analyzer.py              # LOC/CC 분석 (동일본 통합)
│       ├── baseline_manager.py           # Git 베이스라인 (동일본 통합)
│       ├── version_info_reader.py        # VersionInfo.h 파싱 (se-ps-deployer에서)
│       ├── ps_config_parser.py           # PowerShell 설정 브릿지 (se-ps-deployer에서)
│       ├── uploaders/
│       │   ├── __init__.py
│       │   └── synology_uploader.py      # Synology NAS 업로더 (se-installer 버전 기반)
│       └── jira/
│           ├── __init__.py
│           ├── client.py                 # JiraClient (인증은 환경변수만 사용)
│           ├── adf_helper.py             # ADF 테이블 빌더 (스키마 설정 가능)
│           └── utils.py                  # 이슈 링크, 알림 등
│
├── cicd-config.schema.json               # 프로젝트 설정 JSON 스키마
└── README.md
```

### 2. 프로젝트별 설정 파일 (`cicd-config.json`)

각 저장소 루트에 하나의 설정 파일만 두면 된다.

```jsonc
// 예: ipis-340hx-host/cicd-config.json
{
  "project_name": "ipis-340hx-host",
  "build": {
    "vs_version": "2017",
    "solution_file": "iPis340HX.sln",
    "configurations": [
      {
        "name": "default",
        "config_string": "release host",
        "platform": "x64",
        "parallel_jobs": 1,
        "output_path": "C:\\intekplus\\iPIS340HX\\Bin",
        "output_type": "absolute"
      },
      {
        "name": "240",
        "config_string": "release host_240",
        "platform": "x64",
        "parallel_jobs": 1,
        "output_path": "C:\\intekplus\\iPIS240\\Bin",
        "output_type": "absolute"
      }
    ]
  },
  "version": {
    "header_file": "VersionInfo.h",
    "prefix": "IPIS340HX"
  },
  "deployment": {
    "deployer_mode": "basic",
    "ftp_path": "E:/FTP_SERVER/sw_release/iPIS-340hx",
    "backup_paths": ["C:\\intekplus\\iPis340HX\\pdb"],
    "table_schema": "basic"
  }
}
```

```jsonc
// 예: ipis-340hx-vision-oversea/cicd-config.json (se-ps-deployer 모드)
{
  "project_name": "ipis-340hx-vision-oversea",
  "build": {
    "vs_version": "2022",
    "solution_file": "ipis-340hx-vision-oversea.sln",
    "configurations": [{
      "name": "default",
      "config_string": "release",
      "platform": "x64",
      "parallel_jobs": 48,
      "output_path": "x64/Release",
      "output_type": "relative"
    }]
  },
  "version": {
    "header_file": "VersionInfo.h",
    "prefix": "MODEL"
  },
  "deployment": {
    "deployer_mode": "ps_config",
    "package_name": "IntekPlus.iPIS-340HX_Overseas.Package",
    "ftp_path": "E:/FTP_SERVER/sw_release/iPIS-340hx/overseas",
    "table_schema": "standard"
  }
}
```

### 3. Composite Actions 설계

#### `actions/msbuild/action.yml` — 5개 빌드 스크립트를 1개로 통합

현재 `build2017.ps1`, `build2017_240.ps1`, `build2022.ps1` x 3개가 모두 동일한 패턴이다. 차이점은 VS 경로, 솔루션, Configuration, Output, 병렬수 뿐이므로 파라미터로 추출.

```yaml
inputs:
  vs_version: { required: true }        # "2017" | "2022"
  solution_file: { required: true }
  configuration: { required: true }
  platform: { default: "x64" }
  parallel_jobs: { default: "1" }
  output_path: { required: true }
  output_type: { default: "relative" }  # "absolute" | "relative"
```

#### `actions/parse-jira-model/action.yml` — JIRA_MODEL JSON 파싱 통합

모든 deployment 워크플로우에 동일한 25줄 PowerShell 블록이 반복됨 → composite action으로 추출.

#### `actions/extract-version/action.yml` — VersionInfo.h 파싱 통합

`header_file`과 `prefix`를 입력받아 `VERSION_INFO` 환경변수를 설정.

#### `actions/run-deployer/action.yml` — Python 배포 실행 통합

서브모듈 내 `python -m deployer`를 호출. `cicd-config.json` 경로를 전달.

### 4. Reusable Workflow 설계

각 저장소의 워크플로우는 **얇은 호출자(thin caller)**만 남긴다.

**현재** (각 저장소 `.github/workflows/basic_deployment.yml` — 100줄 이상):
```yaml
# JIRA_MODEL 파싱 (25줄), checkout, 빌드, 버전추출, ZIP, Python 실행...
```

**변경 후** (각 저장소에 남는 것):
```yaml
name: Deployment
on:
  workflow_dispatch:
    inputs:
      JIRA_ISSUE_KEY: { type: string }
      JIRA_MAIN_ISSUE_KEY: { type: string }
      JIRA_SW_TYPE: { type: string }
      JIRA_MODEL: { type: string }
      JIRA_TEST_PHASE: { type: string }
      JIRA_TEST_STEP: { type: string }

jobs:
  deploy:
    uses: IntekPlusSE/cicd-shared-module/.github/workflows/reusable-deployment.yml@main
    with:
      config_name: default
      JIRA_ISSUE_KEY: ${{ inputs.JIRA_ISSUE_KEY }}
      JIRA_MAIN_ISSUE_KEY: ${{ inputs.JIRA_MAIN_ISSUE_KEY }}
      JIRA_SW_TYPE: ${{ inputs.JIRA_SW_TYPE }}
      JIRA_MODEL: ${{ inputs.JIRA_MODEL }}
      JIRA_TEST_PHASE: ${{ inputs.JIRA_TEST_PHASE }}
      JIRA_TEST_STEP: ${{ inputs.JIRA_TEST_STEP }}
    secrets: inherit
```

> **주의**: GitHub reusable workflow의 `uses:`는 서브모듈 경로가 아니라 **조직/저장소 경로**로 참조해야 한다. 따라서 `cicd-shared-module`은 별도 GitHub 저장소로 존재하며, 각 프로젝트에서는 (1) 서브모듈로 Python/PS1 코드를 가져오고 (2) `uses:` org 경로로 reusable workflow를 참조한다.

### 5. Python 통합 배포 모듈 설계

#### 진입점 (`__main__.py`)

```python
"""python -m deployer --config cicd-config.json [--build-config default]"""
def main():
    config = load_config(args.config)
    mode = config.deployment.deployer_mode  # "basic" | "ps_config" | "installer"

    if mode == "basic":
        run_deployment(env, config)        # 현재 basic_deployer_nas 흐름
    elif mode == "ps_config":
        run_ps_deployment(env, config)     # 현재 se-ps-deployer 흐름
    elif mode == "installer":
        run_installer_deployment(env, config)  # 현재 se-installer-deployer 흐름
```

#### JiraClient — 인증 일원화

현재 hardcoded 토큰이 3곳에 있음 → **환경변수 전용**으로 통합:
```python
class JiraClient:
    def __init__(self):
        self.jira_url = os.environ["JIRA_URL"]
        self.username = os.environ["JIRA_USERNAME"]
        self.api_token = os.environ["JIRA_API_TOKEN"]
```

#### ADF 테이블 스키마 — 설정 가능

```python
SCHEMAS = {
    "basic": ["Phase", "Step", "Date", "BaseLine", "Version", "LOC",
              "Deployment Result", "Commit Log", "TR", "FTP PATH"],   # 10열
    "standard": ["Phase", "Step", "Date", "BaseLine", "Version", "LOC",
                 "Deployment Result", "Commit Log"],                   # 8열
}
```

`cicd-config.json`의 `deployment.table_schema`로 선택.

### 6. Jira Automation (Groovy) 변경

`deployment.groovy`의 `triggerPipeline()` 함수는 구조 변경 없음. `workflow_dispatch` inputs가 동일하게 유지되므로 Jira 측은 변경 불필요. 단, hardcoded 토큰을 Jira Automation 변수로 교체 필요.

---

## 마이그레이션 전략

### Phase 0: 준비
- [ ] `cicd-shared-module` GitHub 저장소 생성
- [ ] hardcoded 자격증명 제거 (JiraUpdater.py, ipis-500i-vision/main.py, deployment.groovy)
- [ ] GitHub Secrets에 `JIRA_URL`, `JIRA_USERNAME`, `JIRA_API_TOKEN` 등록 (org 레벨)

### Phase 1: Python 모듈 통합
- [ ] `deployer/` 패키지 생성 (basic_deployer_nas의 deployment_core.py 기반)
- [ ] 동일 모듈 통합: code_analyzer, baseline_manager, SynologyUploader
- [ ] JiraClient 통합 (환경변수 인증 + 스키마 설정 가능 테이블)
- [ ] `__main__.py` 진입점 (--config 인자로 cicd-config.json 수신)

### Phase 2: Actions/Workflows 생성
- [ ] Composite actions 4개 생성 (parse-jira-model, extract-version, msbuild, run-deployer)
- [ ] `Invoke-MSBuild.ps1` 통합 빌드 스크립트
- [ ] Reusable workflows 생성 (reusable-build.yml, reusable-deployment.yml)

### Phase 3: 파일럿 마이그레이션 — ipis-500g-vision
가장 단순한 프로젝트(VS2022, relative path, basic 모드)로 먼저 검증.
- [ ] 서브모듈 추가: `git submodule add <cicd-shared-module-url>`
- [ ] `cicd-config.json` 생성
- [ ] 워크플로우를 thin caller로 교체 (기존 파일은 `.bak` 보관)
- [ ] Jira에서 트리거하여 전체 파이프라인 검증

### Phase 4: 나머지 프로젝트 마이그레이션
- [ ] ipis-340hx-host (2개 configuration)
- [ ] ipis-340hx-vision-oversea (ps_config 모드)
- [ ] ipis-500i-vision (installer 모드 — 가장 복잡)

### Phase 5: 정리
- [ ] 러너의 `D:\5.script\` 기존 스크립트 → 서브모듈 경로로 전환
- [ ] GitHub vars (`SCRIPT_PATH`, `SHELL_SCRIPT_PATH`) 업데이트 또는 제거
- [ ] 기존 standalone 스크립트 아카이브

---

## 검증 방법

1. **단위 테스트**: 통합된 Python 모듈별 테스트 (code_analyzer, baseline_manager, uploaders, jira)
2. **파이프라인 테스트**: 파일럿 프로젝트(ipis-500g-vision)에서 Jira 이슈 전환 → GitHub Actions 트리거 → 빌드 → Synology 업로드 → Jira 업데이트 전체 흐름 확인
3. **롤백 확인**: 기존 워크플로우 `.bak` 파일로 즉시 롤백 가능한지 확인

---

## 변경되지 않는 것

- Jira Automation(`deployment.groovy`)의 `workflow_dispatch` 호출 구조
- `workflow_dispatch` inputs 스키마 (JIRA_ISSUE_KEY 등 6개 필드)
- self-hosted 러너의 Windows/MSBuild 환경
- 각 프로젝트의 `Directory.Build.props`, `.gitmodules` (C++ 빌드 의존성)

---
---

# Plan 2: Jira 워크플로우 트리거 구조 개선

## Context

### 현재 문제점

**1. 저장소 추가 시 수동 작업이 과다**

새 저장소를 배포 파이프라인에 등록하려면:
1. Jira에서 배포 Task(상위 이슈) 생성
2. 모듈별 Sub-task 수동 생성 (Vision, Host 등)
3. 각 Sub-task의 `customfield_12142`(pipeline URL)에 workflow_dispatch URL을 **수동 입력**
   - 예: `https://api.github.com/repos/IntekPlusSE/ipis-500g-vision/actions/workflows/basic_deployment.yml/dispatches`
4. Sub-task의 `summary`를 모듈명과 정확히 맞춰야 Target S/W 매칭이 작동

→ 저장소가 추가될 때마다 이 과정을 반복. 오타나 URL 실수 시 파이프라인이 실패하며, 어디서 실패했는지 추적이 어려움.

**2. main 브랜치만 배포 가능**

`deployment.groovy`의 `triggerPipeline()`에서 `ref: "main"`이 하드코딩되어 있음 (167번 줄):
```groovy
payload = [
    ref: "main",       // ← 하드코딩
    inputs: inputs
]
```

→ 핫픽스 브랜치나 릴리즈 브랜치에서의 배포가 불가능. 개발 중인 feature 브랜치 검증 배포도 불가.

**3. Sub-task 기반 구조의 한계**

- 파이프라인 URL이 Jira 이슈 필드에 분산 저장되어 있어 **어떤 저장소가 등록되어 있는지 한 눈에 파악 불가**
- Sub-task를 삭제하거나 수정하면 배포가 깨짐
- 모델(iPIS-340HX, iPIS-500G 등)과 저장소의 매핑이 암묵적 (summary 문자열 매칭)

### 현재 호출 흐름 (상세)

```
Jira 상위 이슈 (DM-22 등)
├── customfield_12407: Target S/W = "ALL" | "Vision" | "Host" | "Installer"
├── customfield_11629: Model = "iPIS-340HX"
├── customfield_11634: Test Phase = "Alpha"
├── customfield_11630: Test Step = "1"
│
├── Sub-task: "Vision" (DM-22-1)
│   └── customfield_12142: https://api.github.com/.../basic_deployment.yml/dispatches
├── Sub-task: "Host" (DM-22-2)
│   └── customfield_12142: https://api.github.com/.../basic_deployment.yml/dispatches
└── Sub-task: "Installer" (DM-22-3)
    └── customfield_12142: https://api.github.com/.../intall.yml/dispatches

deployment.groovy:
  1. 상위 이슈에서 Target S/W 읽기
  2. getSubTaskKeys()로 하위 이슈 목록 조회
  3. 각 Sub-task의 summary와 Target S/W 매칭
  4. 매칭된 Sub-task의 pipeline URL로 workflow_dispatch 호출 (ref: "main")
```

---

## 개선 설계

### 핵심 아이디어: Pipeline Registry로 Sub-task 의존성 제거

Sub-task에 파이프라인 URL을 저장하는 대신, **중앙 집중식 Pipeline Registry**를 사용하여 모델 → 모듈 → 저장소 매핑을 관리한다.

### 1. Pipeline Registry (`pipeline-registry.json`)

`cicd-shared-module` 저장소에 등록부 파일을 둔다. 새 저장소 추가 시 이 JSON에 한 줄만 추가하면 된다.

```jsonc
{
  "models": {
    "iPIS-340HX": {
      "jira_issue_key": "DM-22",
      "modules": {
        "vision": {
          "repo": "IntekPlusSE/ipis-340hx-vision-oversea",
          "workflow": "deployment.yml",
          "default_branch": "main"
        },
        "host": {
          "repo": "IntekPlusSE/ipis-340hx-host",
          "workflow": "basic_deployment.yml",
          "default_branch": "main"
        }
      }
    },
    "iPIS-240HX": {
      "jira_issue_key": "DM-23",
      "modules": {
        "host": {
          "repo": "IntekPlusSE/ipis-340hx-host",
          "workflow": "basic_deployment_240.yml",
          "default_branch": "main"
        }
      }
    },
    "iPIS-500G": {
      "jira_issue_key": "DM-74",
      "modules": {
        "vision": {
          "repo": "IntekPlusSE/ipis-500g-vision",
          "workflow": "basic_deployment.yml",
          "default_branch": "main"
        }
      }
    },
    "iPIS-500I": {
      "jira_issue_key": "DM-3",
      "modules": {
        "vision": {
          "repo": "IntekPlusSE/ipis-500i-vision",
          "workflow": "basic_deployment.yml",
          "default_branch": "main"
        },
        "installer": {
          "repo": "IntekPlusSE/ipis-500i-vision",
          "workflow": "intall.yml",
          "default_branch": "main"
        }
      }
    }
  }
}
```

**새 저장소 추가 시**: JSON에 항목 추가 → PR 머지. Sub-task 생성 불필요.

### 2. 브랜치 선택 지원

#### 방안 A: Jira 커스텀 필드 추가

상위 이슈에 `customfield_XXXXX` (Deploy Branch) 텍스트 필드를 추가한다.

```
Deploy Branch: [main]  ← 기본값
              [hotfix/v2.3.1]  ← 핫픽스 배포 시
              [release/2024Q1]  ← 릴리즈 브랜치 배포 시
```

#### 방안 B: 모듈별 브랜치 지정 (Sub-task 활용)

기존 Sub-task 구조를 유지하되, Sub-task에 브랜치 필드를 추가한다. 이 경우 Registry의 `default_branch`는 Sub-task에 브랜치가 지정되지 않았을 때의 폴백이 된다.

#### 권장: 방안 A

Sub-task 의존성을 제거하는 것이 Plan 2의 목적이므로, 상위 이슈 레벨에서 브랜치를 지정하는 방안 A를 권장한다. 모듈별로 다른 브랜치가 필요한 케이스는 거의 없으며, 있더라도 inputs에 브랜치 오버라이드를 추가하면 된다.

### 3. 개선된 deployment.groovy 설계

```groovy
// ─── 변경 전 ───
// Sub-task를 순회하며 각 Sub-task의 customfield_12142(URL)로 트리거
subtaskKeys.each { subKey ->
    def subData = fetchIssueData(subKey)
    def pipelineURL = subData.url        // Sub-task에 저장된 URL
    triggerPipeline(subKey, issueKey, pipelineURL, ...)
}

// ─── 변경 후 ───
// Pipeline Registry에서 모델-모듈 매핑을 조회하여 트리거
def registry = fetchPipelineRegistry()   // cicd-shared-module 저장소에서 JSON 로드
def modelConfig = registry.models[modelName]

def targetModules = resolveTargetModules(modelConfig, targetSWValues)
targetModules.each { moduleName, moduleConfig ->
    def dispatchUrl = buildDispatchUrl(moduleConfig.repo, moduleConfig.workflow)
    def branch = parentData.deployBranch ?: moduleConfig.default_branch
    triggerGitHubWorkflow(dispatchUrl, branch, issueKey, mainKey, moduleName, ...)
}
```

#### 핵심 함수 변경

**`fetchPipelineRegistry()`** — GitHub API로 Registry JSON을 가져옴:
```groovy
def fetchPipelineRegistry() {
    def url = "https://api.github.com/repos/IntekPlusSE/cicd-shared-module/contents/pipeline-registry.json"
    def conn = new URL(url).openConnection()
    conn.setRequestProperty("Authorization", "Bearer ${GITHUB_TOKEN}")
    conn.setRequestProperty("Accept", "application/vnd.github.raw+json")
    def body = conn.inputStream.text
    return new JsonSlurper().parseText(body)
}
```

**`resolveTargetModules()`** — Target S/W 값으로 실행 대상 모듈 결정:
```groovy
def resolveTargetModules(modelConfig, targetSWValues) {
    if (targetSWValues.contains("ALL")) {
        return modelConfig.modules
    }
    return modelConfig.modules.findAll { name, config ->
        targetSWValues.any { it.toLowerCase() == name.toLowerCase() }
    }
}
```

**`buildDispatchUrl()`** — repo + workflow로 URL 자동 생성:
```groovy
def buildDispatchUrl(String repo, String workflow) {
    return "https://api.github.com/repos/${repo}/actions/workflows/${workflow}/dispatches"
}
```

→ Sub-task에서 URL을 읽을 필요가 없어짐. Registry가 single source of truth.

**`triggerGitHubWorkflow()`** — 브랜치 파라미터 지원:
```groovy
def triggerGitHubWorkflow(String url, String branch, ...) {
    def payload = [
        ref: branch,          // ← "main" 하드코딩 제거, 파라미터로 수신
        inputs: [
            JIRA_ISSUE_KEY: issueKey,
            JIRA_MAIN_ISSUE_KEY: mainKey,
            JIRA_SW_TYPE: moduleName,
            JIRA_MODEL: JsonOutput.toJson(detail),
            JIRA_TEST_PHASE: detail.phase,
            JIRA_TEST_STEP: detail.step
        ]
    ]
    // ... HTTP POST
}
```

### 4. 변경 후 호출 흐름

```
Jira 상위 이슈 (DM-22)
├── customfield_12407: Target S/W = "ALL"
├── customfield_11629: Model = "iPIS-340HX"
├── customfield_XXXXX: Deploy Branch = "main" (또는 "hotfix/v2.3.1")
│
│  (Sub-task 불필요)
│
deployment.groovy:
  1. 상위 이슈에서 Model, Target S/W, Deploy Branch 읽기
  2. fetchPipelineRegistry()로 cicd-shared-module의 JSON 로드
  3. Model로 저장소/워크플로우 매핑 조회
  4. Target S/W로 실행 대상 모듈 필터링
  5. 각 모듈의 workflow_dispatch 호출 (ref = Deploy Branch)
```

### 5. 저장소 온보딩 비교

#### 현재 (Sub-task 기반)
1. Jira에서 상위 Task 생성
2. Sub-task 수동 생성 (모듈별)
3. 각 Sub-task에 workflow_dispatch URL 수동 입력
4. summary를 모듈명과 정확히 일치시킴
5. 저장소에 workflow YAML 작성
6. GitHub vars에 스크립트 경로 설정

→ **6단계, 오류 발생 가능**

#### 개선 후 (Registry 기반)
1. `pipeline-registry.json`에 모델/모듈 항목 추가 (PR)
2. 저장소에 `cicd-config.json` + thin caller workflow 추가 (Plan 1의 서브모듈)

→ **2단계, 코드 리뷰로 검증 가능**

---

## Plan 1과의 관계

Plan 1 (CI/CD 모듈화)과 Plan 2 (Jira 트리거 개선)는 독립적으로 진행 가능하되, 조합하면 시너지가 있다:

| 영역 | Plan 1만 | Plan 2만 | Plan 1 + Plan 2 |
|------|---------|---------|----------------|
| 워크플로우 YAML | 정형화된 thin caller | 기존 YAML 유지 | 정형화된 thin caller |
| 파이프라인 트리거 | Sub-task + URL 수동입력 | Registry 자동 조회 | Registry 자동 조회 |
| 빌드/배포 스크립트 | 공유 모듈 (서브모듈) | 기존 러너 로컬 | 공유 모듈 (서브모듈) |
| 브랜치 선택 | main 고정 | 유동적 | 유동적 |
| 저장소 추가 | 4단계 | 3단계 | **2단계** |

**권장 순서**: Plan 1 → Plan 2. Plan 1으로 각 저장소의 워크플로우가 정형화된 후에 Registry를 도입하면, `workflow` 필드가 모든 저장소에서 동일한 이름(`deployment.yml`)으로 수렴하여 Registry가 더 단순해진다.

---

## 마이그레이션 전략

### Phase A: Jira 필드 준비
- [ ] Deploy Branch 커스텀 필드 추가 (텍스트, 기본값 "main")
- [ ] 기존 상위 이슈에 Deploy Branch 기본값 설정

### Phase B: Pipeline Registry 구성
- [ ] `cicd-shared-module` 저장소에 `pipeline-registry.json` 생성
- [ ] 현재 운영 중인 모든 모델/모듈/저장소 매핑 등록
- [ ] JSON Schema 검증 추가

### Phase C: deployment.groovy 교체
- [ ] `fetchPipelineRegistry()` 함수 구현
- [ ] `resolveTargetModules()` 함수 구현
- [ ] `buildDispatchUrl()` 함수 구현
- [ ] `triggerGitHubWorkflow()`에서 `ref` 파라미터화
- [ ] hardcoded GitHub/Bitbucket 토큰 제거 → ScriptRunner 변수로 이전
- [ ] 기존 `triggerPipeline()` 함수는 폴백용으로 보존 (Registry 조회 실패 시)

### Phase D: Sub-task 정리
- [ ] Registry 기반 트리거가 안정화된 후 기존 Sub-task의 pipeline URL 필드 제거
- [ ] 불필요한 Sub-task 아카이브 (이력 보존)
- [ ] Bitbucket Pipeline 관련 코드 정리 (GitHub 전환 완료 후)

---

## 검증 방법

1. **단위 검증**: `pipeline-registry.json`의 모든 URL이 유효한지 GitHub API로 확인하는 스크립트
2. **Dry-run 모드**: `deployment.groovy`에 `DRY_RUN=true` 모드 추가 — 실제 트리거 없이 "어떤 저장소의 어떤 워크플로우를 어떤 브랜치로 호출할 것인지" 로그만 출력
3. **병행 운영**: 기존 Sub-task 기반 + Registry 기반을 동시에 실행하고 결과 비교 (Registry 결과만 로그, Sub-task로 실제 트리거)
4. **브랜치 테스트**: Deploy Branch에 test 브랜치를 지정하여 main이 아닌 브랜치 배포 확인
