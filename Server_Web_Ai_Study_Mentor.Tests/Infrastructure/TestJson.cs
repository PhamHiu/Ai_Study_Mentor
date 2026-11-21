using System.Text.Json;
using System.Text.Json.Nodes;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>JSON giống hệt cấu hình MVC của server (<c>JsonSerializerDefaults.Web</c>: camelCase, không phân biệt hoa thường).</summary>
internal static class TestJson
{
    public static readonly JsonSerializerOptions Options = new(JsonSerializerDefaults.Web);

    public static T Deserialize<T>(string json) =>
        JsonSerializer.Deserialize<T>(json, Options) ?? throw new InvalidOperationException($"JSON null: {json}");

    public static JsonNode SerializeToNode(object value) =>
        JsonSerializer.SerializeToNode(value, value.GetType(), Options) ?? throw new InvalidOperationException("JSON null");
}
