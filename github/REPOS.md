# Source Repositories

이 프로젝트에서 참조하는 원본 저장소 목록. 필요 시 `git clone`하여 사용.

## 배포 도구 (Python)

| 디렉토리명 | URL | 설명 |
|-----------|-----|------|
| basic_deployer_nas | https://github.com/IntekPlusSE/basic_deployer_nas.git | 핵심 배포 자동화 도구 |
| se-ps-deployer | https://github.com/IntekPlusSE/se-ps-deployer.git | PowerShell 기반 배포 오케스트레이터 |
| se-installer-deployer | https://github.com/IntekPlusSE/se-installer-deployer.git | 인스톨러 배포 도구 |

## C++ 프로젝트

| 디렉토리명 | URL | 설명 |
|-----------|-----|------|
| ipis-340hx-host | https://github.com/IntekPlusSE/ipis-340hx-host.git | iPIS-340HX 호스트 SW (VS2017) |
| ipis-340hx-vision-oversea | https://github.com/IntekPlusSE/ipis-340hx-vision-oversea.git | iPIS-340HX 비전 SW 해외버전 (VS2022) |
| ipis-500g-vision | https://github.com/IntekPlusSE/ipis-500g-vision.git | iPIS-500G 비전 SW (VS2022) |
| ipis-500i-vision | https://github.com/IntekPlusSE/ipis-500i-vision.git | iPIS-500I 비전 SW (VS2022) |

## Clone 방법

```bash
# 전체 clone
cd github/
repos=(
  "https://github.com/IntekPlusSE/basic_deployer_nas.git"
  "https://github.com/IntekPlusSE/se-ps-deployer.git"
  "https://github.com/IntekPlusSE/se-installer-deployer.git"
  "https://github.com/IntekPlusSE/ipis-340hx-host.git"
  "https://github.com/IntekPlusSE/ipis-340hx-vision-oversea.git"
  "https://github.com/IntekPlusSE/ipis-500g-vision.git"
  "https://github.com/IntekPlusSE/ipis-500i-vision.git"
)
for repo in "${repos[@]}"; do git clone "$repo"; done

# 개별 clone
git clone https://github.com/IntekPlusSE/ipis-500g-vision.git
```
