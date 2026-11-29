# Web Admin data model

The Web Admin and Android API share this EF Core model. The ERD shows primary and foreign keys. The UML class diagram shows entity properties, associations and interface realizations.

## Entity–relationship diagram

```mermaid
erDiagram
    users {
        bigint user_id PK
    }
    conversations {
        bigint conversation_id PK
        bigint user_id FK
    }
    messages {
        bigint message_id PK
        bigint conversation_id FK
    }
    conversation_summary {
        bigint conversation_id PK, FK
    }
    games {
        bigint game_id PK
        bigint user_id FK
        bigint conversation_id FK
    }
    quizzes {
        bigint quiz_id PK
        bigint user_id FK
        bigint game_id FK
    }
    questions {
        bigint question_id PK
        bigint quiz_id FK
    }
    quiz_attempts {
        bigint attempt_id PK
        bigint quiz_id FK
        bigint user_id FK
    }
    quiz_answers {
        bigint answer_id PK
        bigint attempt_id FK
        bigint question_id FK
    }
    xp_ledger {
        bigint id PK
        bigint user_id FK
    }
    level_rewards {
        bigint reward_id PK
    }
    user_level_rewards {
        bigint id PK
        bigint user_id FK
        bigint reward_id FK
    }
    notifications {
        bigint notification_id PK
        bigint user_id FK
        bigint created_by_admin FK
    }
    feedback {
        bigint id PK
        bigint user_id FK
    }
    ai_models {
        bigint model_id PK
    }
    ai_usage_logs {
        bigint id PK
        bigint user_id FK
        bigint model_id FK
    }
    app_settings {
        varchar setting_key PK
        bigint updated_by FK
    }
    sync_logs {
        bigint id PK
        bigint user_id FK
    }
    users ||..o{ conversations : user_id
    conversations ||..o{ messages : conversation_id
    conversations ||--o| conversation_summary : conversation_id
    users ||..o{ games : user_id
    conversations |o..o{ games : conversation_id
    games ||..o{ quizzes : game_id
    users ||..o{ quizzes : user_id
    quizzes ||..o{ questions : quiz_id
    quizzes ||..o{ quiz_attempts : quiz_id
    users ||..o{ quiz_attempts : user_id
    quiz_attempts ||..o{ quiz_answers : attempt_id
    questions ||..o{ quiz_answers : question_id
    users ||..o{ xp_ledger : user_id
    users ||..o{ user_level_rewards : user_id
    level_rewards ||..o{ user_level_rewards : reward_id
    users ||..o{ notifications : user_id
    users |o..o{ notifications : created_by_admin
    users ||..o{ feedback : user_id
    users ||..o{ ai_usage_logs : user_id
    ai_models |o..o{ ai_usage_logs : model_id
    users |o..o{ app_settings : updated_by
    users ||..o{ sync_logs : user_id
```

## UML class diagram

```mermaid
classDiagram
    direction TB
    class User {
        +long UserId
        +string? Email
        +Guid AuthUserId
        +string? DisplayName
        +string Role
        +string? EducationLevel
        +DateOnly? BirthDate
        +string? UrlAvt
        +bool IsMinor
        +string? ConsentStatus
        +string? ExplanationStyle
        +string? Subjects
        +long TotalXp
        +int Level
        +int CurrentStreak
        +int LongestStreak
        +string? FcmToken
        +string Status
        +DateTime CreatedAt
        +DateTime UpdatedAt
        +long RowVersion
        +long SyncSeq
    }
    class Conversation {
        +long ConversationId
        +long UserId
        +string? Title
        +string? Subject
        +bool IsFavorite
        +DateTime CreatedAt
        +DateTime UpdatedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class Message {
        +long MessageId
        +long ConversationId
        +string Sender
        +string Content
        +string? ImageUrl
        +bool Bookmark
        +Guid? RequestId
        +string? RequestState
        +DateTime CreatedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class ConversationSummary {
        +long ConversationId
        +string Summary
        +DateTime UpdatedAt
    }
    class Game {
        +long GameId
        +long UserId
        +long? ConversationId
        +string GameMode
        +string? Topic
        +DateTime CreatedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class Quiz {
        +long QuizId
        +long UserId
        +long GameId
        +Guid Uid
        +string? Title
        +decimal TotalPoints
        +int? TimeLimitMinutes
        +string DifficultyQuizzes
        +int XpReward
        +DateTime CreatedAt
    }
    class Question {
        +long QuestionId
        +long QuizId
        +Guid Uid
        +string QuestionText
        +string QuestionType
        +string? OptionA
        +string? OptionB
        +string? OptionC
        +string? OptionD
        +string CorrectAnswer
        +string AcceptedAnswers
        +string? Explanation
        +string DifficultyQuestions
        +decimal Points
        +int Position
    }
    class QuizAttempt {
        +long AttemptId
        +long QuizId
        +long UserId
        +string Status
        +decimal? Score
        +bool IsXpRewarded
        +Guid RequestId
        +DateTime StartedAt
        +DateTime? CompletedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class QuizAnswer {
        +long AnswerId
        +long AttemptId
        +long QuestionId
        +string? SelectedAnswer
        +bool IsCorrect
        +decimal PointsEarned
        +bool NeedRemember
    }
    class XpLedger {
        +long Id
        +long UserId
        +string SourceType
        +Guid SourceRefUid
        +int XpAmount
        +DateTime CreatedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class LevelReward {
        +long RewardId
        +int LevelRequired
        +string RewardName
        +string? Description
        +string RewardType
        +string RewardValue
        +int? QuantityRemaining
        +DateTime CreatedAt
    }
    class UserLevelReward {
        +long Id
        +long UserId
        +long RewardId
        +string Status
        +DateTime UnlockedAt
        +DateTime? ClaimedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class Notification {
        +long NotificationId
        +long UserId
        +long? CreatedByAdmin
        +string Type
        +string Title
        +string Body
        +bool IsRead
        +string Status
        +DateTime? ScheduledAt
        +DateTime? SentAt
        +DateTime CreatedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class Feedback {
        +long Id
        +long UserId
        +string Category
        +string Content
        +string Status
        +string? AdminNote
        +DateTime CreatedAt
        +DateTime UpdatedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class AiModel {
        +long ModelId
        +string Provider
        +string Model
        +string BaseUrl
        +string ApiKey
        +decimal InputPricePer1M
        +decimal OutputPricePer1M
    }
    class AiUsageLog {
        +long Id
        +long UserId
        +long? ModelId
        +string Feature
        +string Provider
        +string Model
        +int InputTokens
        +int OutputTokens
        +decimal CostUsd
        +string Status
        +string? ErrorMessage
        +DateTime CreatedAt
        +Guid Uid
        +long RowVersion
        +long SyncSeq
        +bool IsDeleted
        +DateTime? DeletedAt
    }
    class AppSetting {
        +string SettingKey
        +string SettingValue
        +string? Description
        +long? UpdatedBy
        +DateTime UpdatedAt
    }
    class SyncLog {
        +long Id
        +long UserId
        +int ItemCount
        +int AppliedCount
        +int IgnoredCount
        +int RetryCount
        +int RejectedCount
        +string? Errors
        +int HttpStatus
        +int DurationMs
        +DateTime CreatedAt
    }
    User "1" -- "0..*" Conversation : UserId
    Conversation "1" -- "0..*" Message : ConversationId
    Conversation "1" -- "0..1" ConversationSummary : ConversationId
    User "1" -- "0..*" Game : UserId
    Conversation "0..1" -- "0..*" Game : ConversationId
    Game "1" -- "0..*" Quiz : GameId
    User "1" -- "0..*" Quiz : UserId
    Quiz "1" -- "0..*" Question : QuizId
    Quiz "1" -- "0..*" QuizAttempt : QuizId
    User "1" -- "0..*" QuizAttempt : UserId
    QuizAttempt "1" -- "0..*" QuizAnswer : AttemptId
    Question "1" -- "0..*" QuizAnswer : QuestionId
    User "1" -- "0..*" XpLedger : UserId
    User "1" -- "0..*" UserLevelReward : UserId
    LevelReward "1" -- "0..*" UserLevelReward : RewardId
    User "1" -- "0..*" Notification : UserId
    User "0..1" -- "0..*" Notification : CreatedByAdmin
    User "1" -- "0..*" Feedback : UserId
    User "1" -- "0..*" AiUsageLog : UserId
    AiModel "0..1" -- "0..*" AiUsageLog : ModelId
    User "0..1" -- "0..*" AppSetting : UpdatedBy
    User "1" -- "0..*" SyncLog : UserId
    class ISyncRow
    <<interface>> ISyncRow
    ISyncRow <|.. Conversation
    ISyncRow <|.. Message
    ISyncRow <|.. Game
    ISyncRow <|.. QuizAttempt
    ISyncRow <|.. XpLedger
    ISyncRow <|.. UserLevelReward
    ISyncRow <|.. Notification
    ISyncRow <|.. Feedback
    ISyncRow <|.. AiUsageLog
```
