# YT Cutter

유튜브 링크로 영상을 받고, 원하는 구간만 잘라서 저장하는 프로그램이에요. Windows와 안드로이드에서 쓸 수 있어요.

## 다운로드

### Windows

**[최신 버전 받기 (YTCutter.exe)](https://github.com/GGang910/yt-cutter/releases/latest/download/YTCutter.exe)**

설치 없이 받은 exe를 바로 실행하면 돼요. Windows 10/11 64비트에서 돌아가요.

> 처음 실행할 때 "Windows의 PC 보호" 창이 뜨면 **추가 정보 → 실행**을 눌러 주세요.
> 코드 서명을 하지 않은 프로그램이라 뜨는 안내예요.

### 안드로이드 (베타)

**[안드로이드 앱 받기 (YTCutter.apk)](https://github.com/GGang910/yt-cutter/releases/download/android-v0.9.0/YTCutter.apk)**

1. 휴대폰에서 위 링크를 눌러 APK를 받아요.
2. 받은 파일을 열고, '출처를 알 수 없는 앱' 설치를 허용해 주세요.
3. 처음 실행할 때 다운로드 도구를 준비하느라 1분쯤 걸려요.

- 안드로이드 8.0 이상에서 돌아가요. (아이폰은 지원하지 않아요)
- 유튜브 앱에서 **공유 → YT Cutter** 를 누르면 링크가 바로 들어가요.
- 받은 영상은 `다운로드/YT Cutter` 폴더에 저장돼요. 설정에서 다른 폴더로 바꿀 수 있어요.
- 새 버전이 나오면 앱 안에서 알려 줘요.

> 베타 버전이에요. 정식 버전(1.0)이 나오면 한 번 지우고 다시 설치해 주세요.

## 기능

- 링크를 붙여넣으면 썸네일·제목·길이 미리보기
- 최고화질 / 1080p / 720p / MP3 / M4A 선택
- 원하는 구간만 다운로드 (`213` → 2:13, `2` → 2:00 처럼 빠르게 입력)
- 받은 영상을 바로 자르기: 바의 양 끝 손잡이로 구간 지정, 무손실 빠른 자르기 / 정확한 자르기 / MP3 추출
- 다운로드한 영상과 자른 영상은 설정한 폴더 한 곳에 저장
- 라이트 / 다크 테마
- 자동 업데이트: 앱은 켤 때 새 버전을 확인하고, 다운로드 엔진(yt-dlp)은 하루 한 번 알아서 최신으로 유지

## 처음 실행할 때

**Windows**: 다운로드·자르기에 필요한 도구를 자동으로 받아요 (처음 한 번, 약 150MB).

- [yt-dlp](https://github.com/yt-dlp/yt-dlp) — 다운로드
- [FFmpeg](https://github.com/BtbN/FFmpeg-Builds) — 자르기·변환
- [Deno](https://github.com/denoland/deno) — yt-dlp가 유튜브를 처리할 때 필요 (Node.js가 설치돼 있으면 생략)

**안드로이드**: 필요한 도구가 앱 안에 들어 있어요 ([youtubedl-android](https://github.com/JunkFood02/youtubedl-android): yt-dlp, Python, FFmpeg, QuickJS). 처음 실행할 때 압축을 풀고 yt-dlp를 최신으로 받아요.

## 주의

저작권이 있는 영상은 개인 소장 용도로만 사용하고, 재배포하지 마세요.
이 프로그램을 사용해서 생기는 책임은 사용자에게 있어요.

## 라이선스

소스 코드는 MIT 라이선스예요. 안드로이드 앱(APK)은 GPL-3.0 라이선스인 youtubedl-android를 포함하므로 GPL-3.0 조건으로 배포돼요.

## 직접 빌드

**Windows**: .NET 10 SDK가 필요해요.

```
dotnet publish YTCutter.csproj -c Release -o publish
```

**안드로이드**: JDK 17, Gradle 8.14, Android SDK(API 36)가 필요해요.

```
cd android
gradle assembleRelease -PappVersion=0.9.0
```
