# CamTextToQR (삼성 카메라 텍스트 → QR 코드 변환 앱)

## 사용 방법 (삼성 갤럭시)
1. 삼성 기본 카메라(또는 갤러리)에서 노란색 **[T]** 아이콘을 눌러 글자를 인식합니다.
2. 원하는 문장이나 URL을 드래그해 선택합니다.
3. 팝업 메뉴에서 **공유 → 텍스트 QR 생성기** 또는 **QR 만들기**를 누르면 상단 편집창에 텍스트가 채워지고, 줄바꿈/공백을 제거한 QR 코드가 즉시 생성됩니다.

## GitHub Actions로 APK 빌드하기 (PC 없이 가능)
1. GitHub에 새 저장소(Repository)를 만들고, 이 폴더 안의 모든 파일(`.github` 폴더 포함)을 업로드합니다.
2. 저장소 상단의 **Actions** 탭으로 이동하면 자동으로 빌드가 시작됩니다(수동 실행도 가능).
3. 빌드가 끝나면 하단의 **Artifacts → CamTextToQR-debug-apk**를 눌러 압축 파일을 내려받은 뒤, 안의 `app-debug.apk`를 설치합니다.

## Android Studio로 빌드하기
1. Android Studio에서 `CamTextToQR` 폴더를 엽니다.
2. Gradle Sync가 완료되면 갤럭시 기기를 연결하거나 에뮬레이터로 실행(**Run**)합니다.
