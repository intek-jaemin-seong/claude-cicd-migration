---
name: onboard-repo
description: 새 저장소를 CI/CD 파이프라인에 온보딩한다. 빌드 스크립트를 분석하여 cicd-config.json, thin caller 워크플로우, pipeline-registry 항목을 자동 생성한다. Use when adding a new repository to the deployment pipeline.
---

# 새 저장소 온보딩

대상 저장소: $ARGUMENTS

## Checklist

- [ ] 빌드 스크립트 분석 완료
- [ ] cicd-config.json 생성
- [ ] deployment.yml (thin caller) 생성
- [ ] pipeline-registry.json 항목 추가
- [ ] 기존 워크플로우 `.bak` 백업

## Phase 1: 저장소 분석

대상 디렉토리에서 다음 파일을 읽고 분석:

1. **build*.ps1** → VS 버전, 솔루션, Configuration, Output Path, 병렬수
2. **BuildScript.ps1** (있으면) → `$Config` 해시테이블에서 추가 설정
3. **VersionInfo.h** (있으면) → `#define` prefix 파악
4. **.github/workflows/*.yml** → 기존 workflow_dispatch inputs, runner group, secrets
5. **.gitmodules** → 서브모듈 구성 확인
6. **README.md** → 모델명, Jira 이슈 키, FTP 경로 정보

## Phase 2: cicd-config.json 생성

```json
{
  "project_name": "<저장소명>",
  "build": {
    "vs_version": "<2017|2022>",
    "solution_file": "<솔루션.sln>",
    "configurations": [{
      "name": "default",
      "config_string": "<release 등>",
      "platform": "x64",
      "parallel_jobs": <1|48>,
      "output_path": "<경로>",
      "output_type": "<absolute|relative>"
    }]
  },
  "version": {
    "header_file": "VersionInfo.h",
    "prefix": "<VERSION_PREFIX>"
  },
  "deployment": {
    "deployer_mode": "<basic|ps_config|installer>",
    "ftp_path": "<FTP 경로>",
    "backup_paths": [],
    "table_schema": "<basic|standard>"
  }
}
```

## Phase 3: Thin Caller Workflow 생성

`.github/workflows/deployment.yml`:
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

## Phase 4: Pipeline Registry 항목 추가

`pipeline-registry.json`에서 해당 모델을 찾아 모듈 추가:
```json
"<module_name>": {
  "repo": "IntekPlusSE/<저장소명>",
  "workflow": "deployment.yml",
  "default_branch": "main"
}
```

## Phase 5: 기존 파일 백업

기존 `.github/workflows/basic_deployment.yml` 등을 `.bak` 확장자로 백업.

## Anti-patterns

- S3 관련 설정 포함 (S3 미사용)
- `upload_target` 필드 추가 (Synology만 사용하므로 불필요)
- 기존 워크플로우를 백업 없이 삭제
- VersionInfo.h가 없는데 version 섹션에 임의의 prefix 지정

## 결과 출력

생성/수정된 파일 목록과 검증 결과를 테이블로 출력:
```
| 파일 | 상태 | 비고 |
|------|------|------|
| cicd-config.json | 생성 | ... |
| .github/workflows/deployment.yml | 생성 | ... |
| pipeline-registry.json | 수정 | ... |
```
