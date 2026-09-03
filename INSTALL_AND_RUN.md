# Table Tennis App - Installation and Running Instructions

## Overview
This is a complete, standalone Table Tennis Booking and Management application built with JavaFX and SQLite.

## System Requirements
- Windows 7 or later (64-bit)
- No additional software installation required (Java runtime is bundled)

## How to Run the Application

### Option 1: Direct Execution (Recommended)
1. Download the `TableTennisApp-Release.zip` from the link https://drive.google.com/drive/folders/1JDabPD-ylH80S09x89RtYheghj4NQ-Ka?usp=sharing
2. Extract the `TableTennisApp-Release.zip` file to any location on your computer
3. Navigate to the extracted folder
4. Double-click `TableTennisApp.exe` to launch the application

That's it! The application will start automatically.

### Option 2: From Command Line
1. Extract the `TableTennisApp-Release.zip` file
2. Open Command Prompt in the TableTennisApp folder
3. Run: `TableTennisApp.exe`

## Features
- **User Authentication**: Login/Signup with secure credentials
- **Booking System**: Book table tennis slots by date, time, and match type (Singles/Doubles)
- **Live Board**: View real-time matches currently in progress
- **Match History**: Track completed matches with results
- **Leaderboard**: See player rankings based on wins
- **Dashboard**: View statistics and recent activity

## Database
The application uses SQLite for data persistence. The database file is automatically created on first run at:

`C:\Users\<YourUser>\AppData\Local\TableTennisApp\tabletennis.db`

No manual database setup is required.

## Troubleshooting

### Application won't start
- Ensure you have Windows 7 or later
- Try running the .exe file as Administrator (right-click → "Run as administrator")
- Verify that the folder structure is intact after extraction

### Database errors
- The application will automatically initialize the database on first launch
- If you encounter issues, simply delete the `tabletennis.db` file and restart the application

## Default Credentials (for testing)
- **CMS ID**: admin
- **Password**: admin123

## Technical Details
- **Framework**: JavaFX 21 (for GUI)
- **Database**: SQLite
- **Java Version**: 25 (included/bundled)
- **Build Tool**: Maven

## Support
For issues or questions, refer to the project source code and documentation.

---

**Enjoy using the Table Tennis App!**

