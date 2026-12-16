# Profiles / Досье app

An app for people's profiles, to keep track of their birthdays, favorite things, and other info that can easily be forgotten. Works offline, with optional sync to your own account on the server

## Features

* Person's profile
* Persons' grouping
* Custom fields
* Wishlist field
* Birthday notifications
* Notification history
* Change history with revert
* Guest mode and user accounts
* Sign up and sign in, also offline
* Cloud sync (Manual or Always)
* Merging local and server data
* Light and dark themes
* English and Russian languages

## Screens

* **Welcome Screen** containing:
    * Sign up
    * Sign in
    * Continue as guest
* **Sign Up / Sign In Screens** containing:
    * Name, email and password fields
    * Cloud sync choice after sign up
    * Option to keep guest data when signing in
* **Main Screen** containing:
    * Search
    * Groups tabs
    * List of persons in selected tab
    * Sync button with sync status
    * Navigation to other screens
* **Profile Screen** containing:
    * Picture (Avatar)
    * Fullname
    * Birthdate and age
    * Where you met this person
    * Group to which the person belongs
    * Contacts with quick actions
    * Some facts
    * Custom fields (info)
* **Edit Person Screen** containing:
    * All the person info fields, but editable
    * Creating a new group or custom field
* **Account Screen** containing:
    * User info from the server
    * Server availability
    * Cloud sync switch and sync mode
    * Last sync time and pending changes
    * Logout
* **Merge Screen** containing:
    * Local persons, groups and fields
    * Matching server item for each of them
    * Choice of what to keep
* **Server Data Screen** containing:
    * Persons currently stored on the server
* **Settings Screen** containing:
    * Account
    * Theme settings
    * Language settings
    * Sync mode and server address
    * Groups settings
    * Custom fields settings
    * History
* **History Screen** containing:
    * Changes made in the last 30 days
    * Revert button for each change
* **Notifications Screen** containing:
    * List of sent birthday reminders

## Screenshots

![screenshot](screenshots/welcome.png)
![screenshot](screenshots/main.png)
![screenshot](screenshots/person.png)
![screenshot](screenshots/create.png)
![screenshot](screenshots/account.png)
![screenshot](screenshots/settings.png)
![screenshot](screenshots/empty.png)
![screenshot](screenshots/notifications.png)

## Structure

* **domain** – plain Kotlin models and logic
    * `Models.kt` – Person, Group, FieldDef, Account and other models
    * `Birthdays.kt` – age, next birthday, reminder days
    * `MergeEngine.kt` – matching and merging local and server data
* **data/local** – Room database
    * `Entities.kt`, `Daos.kt`, `AppDb.kt` – tables, queries, database (one per account)
    * `EntityMappers.kt` – entity ↔ domain model
* **data/remote** – Retrofit
    * `ProfilesApi.kt` – server endpoints
    * `Dtos.kt`, `DtoMappers.kt` – server JSON and DTO ↔ domain model
    * `RemoteDataSource.kt` – network calls and error handling
* **data** – repositories
    * `ProfilesRepository.kt` – all local data, history, queued changes
    * `SyncRepository.kt` – push, pull, photos, user profile
    * `AuthRepository.kt` – sign up, sign in, logout
    * `accounts/` – accounts on the phone, password hashing
    * `PhotoStorage.kt`, `Prefs.kt` – photos and app settings
* **sync** – `SyncManager.kt` (when and how to sync), `SyncWorker.kt` (background sync)
* **notifications** – `BirthdayWorker.kt` (daily reminders), `NotificationHelper.kt`
* **ui** – a folder per screen with its Screen and ViewModel, plus `components`, `navigation`, `theme`
* `ProfilesApp.kt` – app setup and switching between guest and accounts
* `MainActivity.kt` – theme, language, messages, navigation

## Data flow

* **Screen → ViewModel → Repository → Room / Server**
* Screens only show the ViewModel state and send user actions
* ViewModels validate input and call repositories
* Repositories read and write Room and call the server through Retrofit
* Room returns `Flow`, so the screens update by themselves after every change
* Three kinds of models: **Entity** (Room table), **DTO** (server JSON), **Domain model** (used by the UI), converted by mappers
* Every change is saved locally and, with sync on, queued as one block for the server
* Queued changes are sent ~10 s after a change, and server changes are received automatically (Always) or by the sync button (Manual)
* The server keeps the main copy, and applies changes in the order they were made
* Without internet everything works from Room, and changes wait until the server is available

## Running instructions

Download and install the APK from the Releases page, or open the project in Android Studio and run it. Create your own account on the Sign Up screen, or continue as a guest
