# TODO — CI/CD 파이프라인 모듈화 작업 목록

> 마지막 업데이트: 2026-03-23

## 의존성 그래프

```
#1 스캐폴딩 ─┬─→ #2 Registry ──→ #9 Groovy 개선 ─┐
             ├─→ #3 cicd-config 생성               │
             ├─→ #7 Composite Actions → #8 Workflows│
             │                                       ▼
#4 Python 분석→ #5 동일모듈 복사 → #6 Jira통합 ──→ #10 전체 검증
```

## Plan 1: CI/CD 모듈화

### Phase 0: 준비

- [ ] **#1** cicd-shared-module 디렉토리 스캐폴딩 생성
  - `actions/`, `workflows/`, `powershell/`, `python/deployer/` 구조 + 빈 `__init__.py` + README.md
  - 선행: 없음

### Phase 1: Python 모듈 통합

- [ ] **#4** Python 배포 모듈 통합 — Phase 1: 분석
  - 3개 모듈(basic_deployer_nas, se-ps-deployer, se-installer-deployer)의 모든 .py 파일을 읽고 중복률/통합 전략 정리
  - 선행: 없음 (코드 수정 없이 분석만)

- [ ] **#5** Python 배포 모듈 통합 — Phase 2: 동일 모듈 복사
  - code_analyzer.py, baseline_manager.py → deployer/ 복사
  - SynologyUploader는 se-installer-deployer 버전 채택, S3 코드 전부 제거
  - 선행: #1, #4

- [ ] **#6** Python 배포 모듈 통합 — Phase 3: JiraClient + config + entry point
  - JiraUpdater 3개 변종 → 통합 JiraClient (환경변수 인증만)
  - config.py (cicd-config.json 로더), __main__.py (모드 분기), adf_helper.py (스키마 설정 가능 테이블)
  - 선행: #5

### Phase 2: Actions/Workflows 생성

- [ ] **#7** Composite Actions 4개 생성
  - parse-jira-model, extract-version, msbuild, run-deployer
  - 기존 워크플로우에서 정확한 코드 블록 추출 → 파라미터화
  - 선행: #1

- [ ] **#8** Reusable Workflows + Invoke-MSBuild.ps1 생성
  - reusable-build.yml, reusable-deployment.yml
  - powershell/Invoke-MSBuild.ps1 (cicd-config.json 기반)
  - 선행: #7

### Phase 3-4: 프로젝트별 설정

- [ ] **#3** 각 프로젝트별 cicd-config.json 생성
  - ipis-340hx-host (2개 config: default + 240)
  - ipis-340hx-vision-oversea (ps_config 모드)
  - ipis-500g-vision (basic 모드)
  - ipis-500i-vision (installer 모드)
  - 선행: #1

---

## Plan 2: Jira 워크플로우 트리거 개선

- [ ] **#2** pipeline-registry.json 생성
  - 모든 모델/모듈/저장소 매핑 등록 (README, 워크플로우에서 추출)
  - 선행: #1

- [ ] **#9** deployment.groovy Registry 기반으로 개선
  - fetchPipelineRegistry(), resolveTargetModules(), buildDispatchUrl() 추가
  - `ref: "main"` 하드코딩 제거 → Deploy Branch 파라미터
  - hardcoded 토큰 제거, 폴백 로직 포함
  - 선행: #2

---

## 최종 검증

- [ ] **#10** 전체 검증 — /validate-registry 실행
  - pipeline-registry.json의 모든 항목이 유효한지 확인
  - CRITICAL/HIGH 0건이면 PASS
  - 선행: #2, #3, #6, #8, #9

---

## 사용 가능한 Agent / Skill

| 태스크 | Agent/Skill |
|--------|-------------|
| #4~#6 | `@python-consolidator` |
| #7~#8 | `@workflow-generator` |
| #9 | `@groovy-updater` |
| #3 | `/generate-config <프로젝트경로>` |
| #10 | `/validate-registry` |
| 새 저장소 추가 시 | `/onboard-repo <프로젝트경로>` |
