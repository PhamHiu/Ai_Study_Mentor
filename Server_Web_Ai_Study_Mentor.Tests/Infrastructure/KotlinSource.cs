using System.Text;
using System.Text.RegularExpressions;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>Một tham số của primary constructor Kotlin. <c>Type</c> không kèm <c>?</c>; <c>Default</c> = chữ nguyên văn sau dấu <c>=</c>.</summary>
internal record KotlinField(string Name, string Type, bool Nullable, string? Default)
{
    public bool HasDefault => Default != null;
}

/// <summary>Một <c>data class</c>. Lớp lồng có tên dạng <c>Ngoai.Trong</c>.</summary>
internal record KotlinClass(string Name, IReadOnlyList<KotlinField> Fields)
{
    public KotlinField Field(string name) =>
        Fields.SingleOrDefault(f => f.Name == name) ?? throw new KeyNotFoundException($"{Name} không có field {name}");
}

/// <summary>Một <c>object</c>: <c>const val</c> (chuỗi đã bỏ ngoặc kép, số giữ nguyên chữ) và <c>val X = listOf(...)</c>.</summary>
internal record KotlinObject(string Name, IReadOnlyDictionary<string, string> Consts, IReadOnlyDictionary<string, IReadOnlyList<string>> Lists);

/// <summary>
/// Đọc file Kotlin của app để test hợp đồng app ⇔ server.
/// GIỚI HẠN: chỉ hỗ trợ cú pháp app đang dùng — <c>data class X(val a: T? = …, …)</c> (có thể có <c>&lt;T&gt;</c> và lớp lồng
/// trong thân <c>{ }</c>), <c>object X { const val A = …; val L = listOf(…) }</c>. Gặp cú pháp khác (class thường, enum,
/// annotation trên tham số, chuỗi <c>"""</c>, object lồng, <c>val</c> không phải <c>listOf</c>…) ⇒ ném lỗi rõ, KHÔNG đoán.
/// </summary>
internal static class KotlinSource
{
    private static readonly Regex ClassRegex = new(@"\bclass\s+(\w+)");
    private static readonly Regex ParamRegex = new(@"^(?:val|var)\s+(\w+)\s*:\s*([^=]+?)\s*(?:=\s*(.+))?$", RegexOptions.Singleline);
    private static readonly Regex ConstRegex = new(@"\bconst\s+val\s+(\w+)\s*=\s*(""(?:[^""\\]|\\.)*""|[^;\n]+)");
    private static readonly Regex ListRegex = new(@"(?<!const\s+)\bval\s+(\w+)\s*=\s*listOf\(([^)]*)\)");
    private static readonly Regex AnyValRegex = new(@"\bval\s+\w+");

    /// <param name="relativePath">Đường dẫn tính từ <see cref="RepoPaths.AppSourceRoot"/>, vd <c>data/remote/dto/record/FeedbackDto.kt</c>.</param>
    public static IReadOnlyList<KotlinClass> ReadClasses(string relativePath)
    {
        var text = Load(relativePath);
        var found = new List<(string Name, int Start, int BodyStart, int BodyEnd, List<KotlinField> Fields)>();

        foreach (Match m in ClassRegex.Matches(text))
        {
            if (!Regex.IsMatch(text[..m.Index], @"\bdata\s+$"))
                throw Unsupported(relativePath, $"'class {m.Groups[1].Value}' không phải data class");

            var i = SkipSpaces(text, m.Index + m.Length);
            if (i < text.Length && text[i] == '<') i = SkipSpaces(text, FindClosing(text, i, '<', '>', relativePath) + 1);
            if (i >= text.Length || text[i] != '(')
                throw Unsupported(relativePath, $"data class {m.Groups[1].Value} không có primary constructor '('");

            var close = FindClosing(text, i, '(', ')', relativePath);
            var fields = SplitTopLevel(text[(i + 1)..close]).Select(p => ParseParam(p, relativePath)).ToList();

            var after = SkipSpaces(text, close + 1);
            var (bodyStart, bodyEnd) = after < text.Length && text[after] == '{'
                ? (after, FindClosing(text, after, '{', '}', relativePath))
                : (-1, -1);

            var outer = found.LastOrDefault(c => c.BodyStart < m.Index && m.Index < c.BodyEnd);
            var name = outer.Name == null ? m.Groups[1].Value : $"{outer.Name}.{m.Groups[1].Value}";
            found.Add((name, m.Index, bodyStart, bodyEnd, fields));
        }

        if (found.Count == 0) throw Unsupported(relativePath, "không có data class nào");
        return found.Select(c => new KotlinClass(c.Name, c.Fields)).ToList();
    }

    /// <summary>Đọc <c>object <paramref name="objectName"/> { … }</c> (tên phải là duy nhất trong file).</summary>
    public static KotlinObject ReadObject(string relativePath, string objectName)
    {
        var text = Load(relativePath);
        var matches = Regex.Matches(text, $@"\bobject\s+{Regex.Escape(objectName)}\s*\{{");
        if (matches.Count != 1) throw Unsupported(relativePath, $"tìm thấy {matches.Count} 'object {objectName}' (cần đúng 1)");

        var open = matches[0].Index + matches[0].Length - 1;
        var body = text[(open + 1)..FindClosing(text, open, '{', '}', relativePath)];
        if (body.Contains('{')) throw Unsupported(relativePath, $"object {objectName} có khối lồng '{{'");

        var consts = new Dictionary<string, string>();
        foreach (Match m in ConstRegex.Matches(body))
            consts.Add(m.Groups[1].Value, Unquote(m.Groups[2].Value.Trim()));

        var lists = new Dictionary<string, IReadOnlyList<string>>();
        foreach (Match m in ListRegex.Matches(body))
            lists.Add(m.Groups[1].Value, SplitTopLevel(m.Groups[2].Value)
                .Select(item => item.StartsWith('"') ? Unquote(item)
                    : consts.TryGetValue(item, out var v) ? v
                    : throw Unsupported(relativePath, $"{objectName}.{m.Groups[1].Value}: phần tử '{item}' không phải chuỗi / const cùng object"))
                .ToList());

        var valCount = AnyValRegex.Matches(body).Count;
        if (valCount != consts.Count + lists.Count)
            throw Unsupported(relativePath, $"object {objectName} có {valCount - consts.Count - lists.Count} 'val' không đọc được (chỉ hỗ trợ const val / listOf)");

        return new KotlinObject(objectName, consts, lists);
    }

    private static string Load(string relativePath)
    {
        var path = Path.Combine(RepoPaths.AppSourceRoot, relativePath);
        if (!File.Exists(path)) throw new FileNotFoundException($"Không có file Kotlin {relativePath}", path);
        return StripComments(File.ReadAllText(path), relativePath);
    }

    private static KotlinField ParseParam(string param, string file)
    {
        var m = ParamRegex.Match(param);
        if (!m.Success) throw Unsupported(file, $"tham số không đọc được: '{param}'");

        var type = Regex.Replace(m.Groups[2].Value, @"\s+", "");
        var nullable = type.EndsWith('?');
        return new KotlinField(m.Groups[1].Value, nullable ? type[..^1] : type, nullable,
            m.Groups[3].Success ? m.Groups[3].Value.Trim() : null);
    }

    /// <summary>Bỏ comment <c>//</c> và <c>/* */</c>, giữ nguyên chuỗi.</summary>
    private static string StripComments(string text, string file)
    {
        var sb = new StringBuilder(text.Length);
        for (var i = 0; i < text.Length; i++)
        {
            if (text[i] == '"')
            {
                var end = EndOfString(text, i, file);
                sb.Append(text, i, end - i + 1);
                i = end;
            }
            else if (text[i] == '/' && i + 1 < text.Length && text[i + 1] == '/')
            {
                while (i < text.Length && text[i] != '\n') i++;
                sb.Append('\n');
            }
            else if (text[i] == '/' && i + 1 < text.Length && text[i + 1] == '*')
            {
                var end = text.IndexOf("*/", i + 2, StringComparison.Ordinal);
                if (end < 0) throw Unsupported(file, "comment /* không đóng");
                sb.Append(' ');
                i = end + 1;
            }
            else sb.Append(text[i]);
        }
        return sb.ToString();
    }

    /// <summary>Vị trí dấu <c>"</c> đóng của chuỗi bắt đầu ở <paramref name="start"/>.</summary>
    private static int EndOfString(string text, int start, string file)
    {
        if (string.CompareOrdinal(text, start, "\"\"\"", 0, 3) == 0) throw Unsupported(file, "chuỗi \"\"\" chưa hỗ trợ");
        for (var i = start + 1; i < text.Length; i++)
        {
            if (text[i] == '\\') i++;
            else if (text[i] == '"') return i;
        }
        throw Unsupported(file, "chuỗi không đóng");
    }

    private static int FindClosing(string text, int openIndex, char open, char close, string file)
    {
        var depth = 0;
        for (var i = openIndex; i < text.Length; i++)
        {
            if (text[i] == '"') i = EndOfString(text, i, file);
            else if (text[i] == open) depth++;
            else if (text[i] == close && --depth == 0) return i;
        }
        throw Unsupported(file, $"không tìm thấy '{close}' đóng cho '{open}' ở vị trí {openIndex}");
    }

    /// <summary>Tách theo dấu phẩy ở mức ngoài cùng (bỏ qua phẩy trong <c>()</c>, <c>&lt;&gt;</c>, <c>[]</c>, chuỗi); bỏ phần tử rỗng (phẩy cuối).</summary>
    private static List<string> SplitTopLevel(string text)
    {
        var parts = new List<string>();
        var depth = 0;
        var start = 0;
        for (var i = 0; i < text.Length; i++)
        {
            switch (text[i])
            {
                case '"': i = EndOfString(text, i, "(tham số)"); break;
                case '(' or '<' or '[': depth++; break;
                case ')' or '>' or ']': depth--; break;
                case ',' when depth == 0:
                    parts.Add(text[start..i]);
                    start = i + 1;
                    break;
            }
        }
        parts.Add(text[start..]);
        return parts.Select(p => p.Trim()).Where(p => p.Length > 0).ToList();
    }

    private static int SkipSpaces(string text, int i)
    {
        while (i < text.Length && char.IsWhiteSpace(text[i])) i++;
        return i;
    }

    private static string Unquote(string value) =>
        value.Length >= 2 && value[0] == '"' && value[^1] == '"' ? Regex.Unescape(value[1..^1]) : value;

    private static NotSupportedException Unsupported(string file, string reason) =>
        new($"KotlinSource ({file}): {reason}. Bổ sung bộ đọc nếu app đổi cách viết.");
}
