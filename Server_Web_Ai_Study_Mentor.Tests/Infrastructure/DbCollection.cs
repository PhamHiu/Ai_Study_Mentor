namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>
/// 1 DB tạm dùng chung cho các test trong collection <c>db</c>. Test ghi dữ liệu phải chạy trong
/// <see cref="PostgresDatabase.ExecInRollbackAsync"/> để không làm bẩn DB chung.
/// Test cần DB sạch (chạy lại script…) tự tạo <see cref="PostgresDatabase"/> riêng.
/// </summary>
public sealed class PostgresFixture : IAsyncLifetime
{
    internal PostgresDatabase Db { get; private set; } = null!;

    public async Task InitializeAsync() => Db = await PostgresDatabase.CreateAsync();

    public async Task DisposeAsync() => await Db.DisposeAsync();
}

[CollectionDefinition("db")]
public sealed class DbCollection : ICollectionFixture<PostgresFixture>;
