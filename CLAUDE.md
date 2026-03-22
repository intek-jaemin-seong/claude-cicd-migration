# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository Overview

CI/CD 자동화 및 배포 도구 모음 저장소. Jira 이슈 상태 전환을 트리거로 GitHub Actions를 통해 C++/C# 프로젝트를 빌드하고, 결과물을 Synology NAS에 업로드하는 파이프라인을 구성한다. 이 저장소의 목적은 현재 각 저장소에 분산된 CI/CD 파이프라인을 하나의 공유 모듈(`cicd-shared-module`)로 정형화하는 것이다.

## Project Structure

```
github/
├── basic_deployer_nas/        # 핵심 배포 자동화 도구 (Python)
├── se-ps-deployer/            # PowerShell 기반 배포 오케스트레이터 (Python + PS1)
├── ipis-340hx-host/           # iPIS-340HX 호스트 SW (C++, VS2017)
├── ipis-340hx-vision-oversea/ # iPIS-340HX 비전 SW 해외버전 (C++, VS2022)
├── ipis-500g-vision/          # iPIS-500G 비전 SW (C++)
├── ipis-500i-vision/          # iPIS-500I 비전 SW (C++)
├── se-installer-deployer/     # 인스톨러 배포 도구
└── se-ps-deployer/            # PowerShell 배포 오케스트레이터
jira/
└── deployment.groovy          # Jira Automation 스크립트
```

## Architecture

### 배포 파이프라인 흐름

1. **Jira Automation** (`jira/deployment.groovy`): 이슈 상태 전환 시 커스텀 필드(Phase, Step, Model, Target SW)를 읽어 GitHub Actions 또는 Bitbucket Pipeline을 트리거
2. **CI/CD Runner**: Self-hosted Windows 러너에서 빌드 실행 (MSBuild + PowerShell)
3. **Python 배포 도구**: 빌드 결과물 패키징, 코드 메트릭 분석, 업로드, Jira 업데이트 수행

### basic_deployer_nas 모듈 구조

`deployment_core.py`가 오케스트레이션 엔진으로 다음 모듈을 조합:
- `code_analyzer.py` — Lizard 기반 LOC/Cyclomatic Complexity 분석
- `baseline_manager.py` — Git 태그 기반 베이스라인 관리 (`Baseline-{ISSUE_KEY}-{TIMESTAMP}`)
- `JiraUpdater.py` — Jira REST API로 이슈 설명/커스텀 필드 업데이트
- `SynologyUploader.py` — Synology NAS 업로드

### se-ps-deployer 모듈 구조

`main.py`가 진입점이며 `s3_pack_tool/` 하위에:
- `config_parser.py` — PowerShell 설정 파싱 (`subprocess.run()` → JSON)
- `version_info_reader.py` — C++ `VersionInfo.h` 파싱 (MAJOR.MINOR.REVISION.BUILD)
- `zipper.py`, `s3_uploader.py`, `JiraUpdater.py`

### 환경변수 체계

- **Jira**: `JIRA_ISSUE_KEY`, `JIRA_MAIN_ISSUE_KEY`, `TR_ISSUE_KEY`, `JIRA_URL`, `JIRA_TEST_PHASE`, `JIRA_TEST_STEP`
- **빌드**: `VERSION_INFO`, `GITHUB_RUN_NUMBER`, `GITHUB_WORKSPACE`, `OUTPUT_PATH`
- **업로드**: `SYNOLOGY_NAS_URL`, `SYNOLOGY_NAS_USERNAME`, `SYNOLOGY_NAS_PASSWORD`
- **백업**: `FTP_PATH`, `BACKUP_PATH`

## Build Commands

### Python 배포 도구
```bash
# basic_deployer_nas
cd github/basic_deployer_nas
pip install -r requirements.txt  # boto3, python-dotenv, requests, lizard, chardet
python main.py

# se-ps-deployer
cd github/se-ps-deployer
pip install -r requirements.txt  # boto3, python-dotenv, requests
python main.py
```

### C++ 프로젝트 (Self-hosted Windows 러너 환경)
```powershell
# VS2017 빌드 (ipis-340hx-host)
powershell -File build2017.ps1

# VS2022 빌드 (ipis-340hx-vision-oversea)
powershell -File build2022.ps1
```

### CI/CD 워크플로우
- GitHub Actions: `.github/workflows/build.yml` — push 이벤트에 트리거, self-hosted Windows 러너
- Bitbucket: `bitbucket-pipelines.yml` — self-hosted Windows 러너 (`buildserver` 태그)
- 동시성 제어: Release 직렬화 (취소 없음)

## Code Analysis

C++ 정적 분석에 CppCheck를 사용한다. 각 프로젝트 루트에 `.cppcheck` 설정 파일 존재.

## Language Mix

- **Python**: 배포 도구 (basic_deployer_nas, se-ps-deployer)
- **C++**: 비전/호스트 프로젝트 (MFC 기반 Windows 앱, VS2017/2022)
- **PowerShell**: 빌드 스크립트 및 설정 생성
- **Groovy**: Jira Automation 스크립트
- **YAML**: GitHub Actions / Bitbucket Pipelines 워크플로우

## Key Patterns

- **Synology NAS 업로드**: 업로드 경로: `{REMOTE_PATH}/{VERSION_TIMESTAMP}/`
- **PowerShell-Python 연동**: PS1 스크립트의 `$Config` 해시테이블을 `subprocess.run()`으로 실행 후 JSON 파싱
- **버전 관리**: C++ `VersionInfo.h` 헤더에서 버전 추출. 없으면 `1.0.0` 폴백
- **Git 서브모듈**: `.gitmodules`로 SharedComponent 등 공유 라이브러리 관리

## Agents & Skills

구현 작업을 자동화하기 위한 agent/skill이 `.claude/` 하위에 구성되어 있다.

### Agents (`.claude/agents/`)
- **python-consolidator** — Python 배포 모듈 3개를 통합 `deployer/` 패키지로 병합
- **workflow-generator** — GitHub Actions Composite Actions + Reusable Workflows 생성
- **groovy-updater** — deployment.groovy를 Pipeline Registry 기반으로 개선

### Skills (`.claude/skills/`)
- **/onboard-repo `<프로젝트경로>`** — 새 저장소 온보딩 (cicd-config.json + thin caller + registry 항목)
- **/generate-config `<프로젝트경로>`** — 기존 빌드 스크립트 분석하여 cicd-config.json 자동 생성
- **/validate-registry** — pipeline-registry.json 전체 검증
