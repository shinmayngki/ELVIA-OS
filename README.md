# ELVIA OS — 디자인 2 Stage56

비공개 ELVIA OS 소스 백업 저장소입니다. **최신 기준 Stage56 (2026-12-11)**.

## 최신 전체 통합 소스 다운로드·복원

GitHub API 전송 크기 제한 때문에 `releases/stage56/part_000.bin`부터 `part_024.bin`까지 **25개 이진 조각**으로 전체 원본 ZIP을 저장했습니다. 모든 조각은 하나의 연속된 17,743,288바이트짜리 원본 ZIP을 순서대로 나눈 것입니다. 원본 파일이 삭제되거나 일부만 저장된 상태가 아닙니다.

1. 비공개 저장소를 ZIP으로 내려받거나 `git clone`으로 복제합니다.
2. 저장소 루트에서 `python3 tools/restore_stage56.py` 를 실행합니다.
3. `releases/stage56/ELVIA_OS_Design2_Stage56_integrated.zip` 파일이 생성되고 SHA-256과 내부 ZIP 무결성이 검사됩니다.
4. 필요한 경우 생성된 ZIP을 풀어 `ELVIA_OS_12.7_FD_OSD264/` 소스 폴더를 사용합니다.

Windows에서도 Python 3을 설치하면 `python tools/restore_stage56.py`를 실행할 수 있습니다.

**전체 ZIP SHA-256:** `d5c5c143503785114a38890aec61e666ad01db949dcf8c6284ff15d479ef1858`  
**전체 파일 수:** 4,311개  
**Stage56 변경분:** `releases/stage56/ELVIA_OS_Design2_Stage56_delta.zip`  
**검증 기록:** `releases/stage56/ELVIA_OS_Design2_Stage56_validation.txt`  
**무결성 기록:** `releases/stage56/ELVIA_OS_Design2_Stage56.sha256`

GitHub Actions의 *Assemble Stage56 source* 워크플로도 동일한 복원·검증을 실행하고 결과를 작업 아티팩트로 저장하도록 구성했습니다. 워크플로의 실제 성공 여부는 별도 확인이 필요합니다.

## 검증 상태

- 호스트 회귀 42/42, 코어 Java 637/637, Android 모의 4/4 통과
- Android APK 빌드·실차·FPS·TalkBack·승인 디자인 캡처 비교 **미실시**
- Stage52 감사 이미지 53장은 승인 고해상도 원본이 아니며 기존 소스의 검수 자료로만 유지
- A안 ELVIA 엠블럼과 누적 기존 코드·디자인 자료 보존

본 저장소의 아카이브는 **Android APK가 아닌 개발 소스**입니다. 별도의 빌드 환경·실기기 검증이 필요합니다.