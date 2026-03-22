---
name: validate-registry
description: pipeline-registry.json의 모든 항목이 유효한지 검증한다. 저장소, 워크플로우, Jira 이슈 키, cicd-config.json 존재 여부를 확인. Use after modifying pipeline-registry.json or onboarding a new repository.
---

# Pipeline Registry 검증

## 검증 항목 (심각도별)

### CRITICAL — 배포 실패 유발
- [ ] 각 모듈의 `repo` 저장소가 `github/` 디렉토리에 존재하는가
- [ ] 해당 저장소에 `.github/workflows/{workflow}` 파일이 존재하는가
- [ ] workflow 파일에 `workflow_dispatch` 트리거가 정의되어 있는가

### HIGH — 기능 장애 가능
- [ ] workflow에 필수 inputs 6개가 모두 정의되어 있는가
  - JIRA_ISSUE_KEY, JIRA_MAIN_ISSUE_KEY, JIRA_SW_TYPE
  - JIRA_MODEL, JIRA_TEST_PHASE, JIRA_TEST_STEP
- [ ] 중복된 `repo + workflow` 조합이 없는가

### MEDIUM — 설정 불일치
- [ ] 각 저장소에 `cicd-config.json`이 존재하는가
- [ ] cicd-config.json의 `project_name`이 저장소명과 일치하는가
- [ ] `default_branch`에 해당하는 브랜치가 실제 존재하는가

### LOW — 개선 권장
- [ ] 모든 모델에 `modules` 필드가 비어있지 않은가
- [ ] workflow 파일명에 오타가 없는가 (예: `intall.yml` → `install.yml`)

## 검증 절차

1. `pipeline-registry.json` 읽기
2. 각 모델 순회 → 각 모듈 순회
3. 위 체크리스트 항목별 검증 실행
4. 결과 집계

## 결과 출력 형식

```
| 모델 | 모듈 | Repo | Workflow | Inputs | Config | 상태 |
|------|------|------|----------|--------|--------|------|
| iPIS-340HX | vision | IntekPlusSE/ipis-340hx-vision-oversea | deployment.yml | OK | OK | PASS |
| iPIS-500I | installer | IntekPlusSE/ipis-500i-vision | intall.yml | OK | MISSING | WARN |
```

심각도별 요약:
```
CRITICAL: 0건 | HIGH: 0건 | MEDIUM: 1건 | LOW: 1건
→ 전체 상태: PASS (CRITICAL/HIGH 0건)
```

## Troubleshooting

| 증상 | 원인 | 해결 |
|------|------|------|
| Workflow 파일 없음 | 저장소에 아직 thin caller 미생성 | `/onboard-repo` 실행 |
| Inputs 누락 | 기존 워크플로우가 reusable workflow 호출이 아님 | workflow 마이그레이션 필요 |
| Config 없음 | 아직 cicd-config.json 미생성 | `/generate-config` 실행 |
| 중복 repo+workflow | 같은 저장소의 같은 워크플로우가 다른 모델에 등록 | 의도적이면 OK (예: 340hx-host가 340HX, 240HX 모두 사용) |
