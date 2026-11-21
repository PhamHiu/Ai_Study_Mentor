namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>Đường dẫn trong repo, tìm bằng cách đi ngược từ thư mục chạy test lên tới gốc repo (thư mục có <c>App_Ai_Study_Mentor</c>).</summary>
internal static class RepoPaths
{
    private const string AppFolder = "App_Ai_Study_Mentor";

    private static readonly Lazy<string> Root = new(() =>
    {
        for (var dir = new DirectoryInfo(AppContext.BaseDirectory); dir != null; dir = dir.Parent)
            if (Directory.Exists(Path.Combine(dir.FullName, AppFolder)))
                return dir.FullName;
        throw new DirectoryNotFoundException($"Không tìm thấy thư mục {AppFolder} khi đi ngược từ {AppContext.BaseDirectory}");
    });

    /// <summary>Gốc mã nguồn Kotlin của app: <c>App_Ai_Study_Mentor/app/src/main/java/com/aistudymentor</c>.</summary>
    public static string AppSourceRoot =>
        Path.Combine(Root.Value, AppFolder, "app", "src", "main", "java", "com", "aistudymentor");

    /// <summary>Thư mục mã nguồn server: <c>Server_Web_Ai_Study_Mentor</c>.</summary>
    public static string ServerSourceRoot => Path.Combine(Root.Value, "Server_Web_Ai_Study_Mentor");
}
