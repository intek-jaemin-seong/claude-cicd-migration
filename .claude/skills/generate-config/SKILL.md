---
name: generate-config
description: 기존 프로젝트의 빌드 스크립트와 워크플로우를 분석하여 cicd-config.json을 자동 생성한다. Use when you need to create a configuration file for an existing project.
---

# cicd-config.json 자동 생성

대상 프로젝트: $ARGUMENTS

## 수행 절차

### 1. 빌드 스크립트 분석

`build*.ps1` 파일에서 추출:

| 소스 코드 패턴 | → config 필드 |
|----------------|---------------|
| MSBuild 경로에 `2017` 포함 | `vs_version: "2017"` |
| MSBuild 경로에 `2022` 포함 | `vs_version: "2022"` |
| `$ScriptRoot\*.sln` | `solution_file` |
| `/p:Configuration="..."` | `config_string` |
| `/p:Platform=...` | `platform` |
| `/m:N` | `parallel_jobs` |
| `$BUILD_PATH = "C:\..."` | `output_path` (absolute) |
| `$BUILD_PATH = Join-Path $ScriptRoot ...` | `output_path` (relative) |

### 2. BuildScript.ps1 분석 (있는 경우)

`$Config` 해시테이블에서:
- `PackageName` → `deployment.package_name`
- `FtpBackupDir` → `deployment.ftp_path`

### 3. VersionInfo.h 분석

```cpp
#define PREFIX_MAJOR_VERSION  1
#define PREFIX_MINOR_VERSION  0
```
→ `version.prefix = "PREFIX"`

### 4. 기존 워크플로우 분석

`.github/workflows/*.yml`에서:
- `runs-on: group` → runner 그룹 정보
- `env: SYNOLOGY_*` → Synology 설정 확인
- `env: FTP_PATH` → FTP 경로

### 5. deployer_mode 판단

| 조건 | mode |
|------|------|
| `vars.SCRIPT_PATH` 사용 | `basic` |
| `vars.SHELL_SCRIPT_PATH` 사용 + BuildScript.ps1 존재 | `ps_config` |
| se-installer-deployer 참조 | `installer` |

### 6. table_schema 판단

| 조건 | schema |
|------|--------|
| TR_ISSUE_KEY, FTP_PATH 환경변수 사용 | `basic` (10열) |
| 그 외 | `standard` (8열) |

## Anti-patterns

- S3 관련 필드 포함 (`s3_bucket`, `s3_key_prefix`, `upload_target`)
- build*.ps1을 읽지 않고 워크플로우만으로 추측
- 여러 configuration이 있는데 하나만 포함 (예: 340hx-host의 default + 240)

## 출력 형식

생성된 JSON을 보여주고, 추출 근거를 테이블로 설명:
```
| 필드 | 값 | 근거 (파일:줄) |
|------|-----|---------------|
```
