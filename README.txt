# AI Quiz Zone - Android Studio project

## Included
- Kotlin Android app, no third-party libraries required
- Purple and white UI theme
- Splash, 3 onboarding pages, Login, Sign Up, Forgot Password
- Home, Categories, Quiz Instructions, Quiz, Results
- Profile, Settings, Leaderboard, Quiz History, About App
- Working sample quiz with 10 questions, score calculation and a countdown

## Open in Android Studio
1. Extract `AI_Quiz_Zone_Android.zip`.
2. Open Android Studio -> Open -> select the `AI_Quiz_Zone_Android` folder.
3. Wait for Gradle Sync. If Android Studio asks to install Android SDK Platform 35, accept.
4. Connect your Android phone with a USB data cable.
5. On the phone, enable Developer options: Settings -> About phone -> tap Build number 7 times.
6. Open Developer options -> enable USB debugging. Accept the RSA prompt on the phone.
7. In Android Studio, select your phone from the device list and press Run ▶.

## Notes
- This is a runnable front-end prototype with local demo quiz data.
- Login/Sign Up currently demonstrate navigation only; they do not create real accounts.
- Leaderboard/history are sample data. No Firebase/database or AI API is connected yet.
- Gradle wrapper files are not included; Android Studio will use/download its configured Gradle distribution during project sync.

## Application Screenshots

### Login Screen
![Login Screen](screenshots/login.png)

### Home Screen
![Home Screen](screenshots/home.png)

### AI Quiz Generator
![AI Quiz Generator](screenshots/quiz%20generator.png)

### Quiz Questions
![Quiz Questions](screenshots/quiz%20questions.png)

### Quiz Result
![Quiz Result](screenshots/quiz%20result.png)

### Result Details
![Result Details](screenshots/result%202.png)

### Profile Screens
![Profile Top](screenshots/profile%201.png)
![Profile Bottom](screenshots/profile%202.png)
