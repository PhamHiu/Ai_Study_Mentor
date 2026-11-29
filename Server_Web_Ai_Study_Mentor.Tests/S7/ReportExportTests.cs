using ClosedXML.Excel;
using Server_Web_Ai_Study_Mentor.Helpers;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Tests.S7;

// Kiểm tra logic lọc khoảng ngày tùy chọn (TimeBuckets.Custom) và xuất Excel (ReportExcel).
// Đây là hàm thuần, không chạm cơ sở dữ liệu, nên chạy độc lập với bộ test Postgres.
public class TimeBucketsTests
{
    [Fact]
    public void Custom_DailyRange_InclusiveDaysAndUtcBounds()
    {
        var b = TimeBuckets.Custom("2026-11-01", "2026-11-05");

        Assert.NotNull(b);
        Assert.Equal("2026-11-01", b!.FromText);
        Assert.Equal("2026-11-05", b.ToText);
        Assert.Equal(5, b.Keys.Count); // 1,2,3,4,5 tháng 11

        // Giờ VN (UTC+7): 00:00 ngày 01/11 = 17:00 ngày 31/10 UTC
        Assert.Equal(DateTimeKind.Utc, b.SinceUtc.Kind);
        Assert.Equal(DateTimeKind.Utc, b.UntilUtc.Kind);
        Assert.Equal(new DateTime(2026, 10, 31, 17, 0, 0, DateTimeKind.Utc), b.SinceUtc);
        Assert.Equal(new DateTime(2026, 11, 5, 17, 0, 0, DateTimeKind.Utc), b.UntilUtc); // hết ngày 05/11 VN
        Assert.True(b.UntilUtc > b.SinceUtc);
    }

    [Fact]
    public void Custom_ReversedRange_IsSwapped()
    {
        var b = TimeBuckets.Custom("2026-11-05", "2026-11-01");
        Assert.NotNull(b);
        Assert.Equal("2026-11-01", b!.FromText);
        Assert.Equal("2026-11-05", b.ToText);
    }

    [Theory]
    [InlineData(null, "2026-11-05")]
    [InlineData("2026-11-01", "")]
    [InlineData("2026-13-40", "2026-11-05")]
    [InlineData("hôm qua", "hôm nay")]
    public void Custom_InvalidInput_ReturnsNull(string? from, string? to)
        => Assert.Null(TimeBuckets.Custom(from, to));

    [Fact]
    public void Custom_MediumRange_BucketsByWeek()
    {
        // ~90 ngày (>31, <=182) => gom theo tuần, mốc đầu là thứ Hai
        var b = TimeBuckets.Custom("2026-01-01", "2026-04-01");
        Assert.NotNull(b);
        foreach (var k in b!.Keys) Assert.Equal(DayOfWeek.Monday, k.DayOfWeek);
        Assert.True(b.Keys.Count is > 10 and < 16);
    }

    [Fact]
    public void Custom_LongRange_BucketsByMonth()
    {
        // ~2 năm (>182) => gom theo tháng, mốc là ngày 1
        var b = TimeBuckets.Custom("2024-01-15", "2026-01-15");
        Assert.NotNull(b);
        Assert.All(b!.Keys, k => Assert.Equal(1, k.Day));
        Assert.Equal(25, b.Keys.Count); // 01/2024 .. 01/2026
    }

    [Fact]
    public void Custom_SpanOver740Days_IsClamped()
    {
        var b = TimeBuckets.Custom("2020-01-01", "2026-01-01");
        Assert.NotNull(b);
        var fromDate = DateTime.Parse(b!.FromText);
        var toDate = DateTime.Parse(b.ToText);
        Assert.True((toDate - fromDate).TotalDays <= 740);
        Assert.NotEqual("2020-01-01", b.FromText); // đã bị cắt bớt
    }
}

public class ReportExcelTests
{
    private static ReportVm Sample() => new(
        "30", NewUsers: 12, Questions: 34, Games: 5, ActiveUsers: 7,
        Trend: new List<DashPoint> { new("01/11", 3, 1), new("02/11", 4, 2) },
        Subjects: new List<SubjectBar> { new("Toán", 9), new("Lý", 4) },
        Features: new List<FeatureUse> { new("chat", 6, 20), new("game", 2, 5) },
        Live: true, Notice: null);

    [Fact]
    public void Build_ProducesValidXlsxWithFourSheets()
    {
        var bytes = ReportExcel.Build(Sample());

        Assert.True(bytes.Length > 0);
        Assert.Equal(0x50, bytes[0]); // 'P'
        Assert.Equal(0x4B, bytes[1]); // 'K' — chữ ký file ZIP/xlsx

        using var ms = new MemoryStream(bytes);
        using var wb = new XLWorkbook(ms);
        Assert.Equal(new[] { "Tổng quan", "Xu hướng", "Môn học", "Chức năng" },
            wb.Worksheets.Select(w => w.Name).ToArray());
    }

    [Fact]
    public void Build_WritesKpiAndTrendValues()
    {
        var bytes = ReportExcel.Build(Sample());
        using var ms = new MemoryStream(bytes);
        using var wb = new XLWorkbook(ms);

        var ov = wb.Worksheet("Tổng quan");
        Assert.Equal(12, ov.Cell("B7").GetValue<int>());  // Người dùng mới
        Assert.Equal(34, ov.Cell("B8").GetValue<int>());  // Câu hỏi đã hỏi
        Assert.Equal(5, ov.Cell("B9").GetValue<int>());   // Game đã tạo
        Assert.Equal(7, ov.Cell("B10").GetValue<int>());  // Người dùng hoạt động

        var tr = wb.Worksheet("Xu hướng");
        Assert.Equal("01/11", tr.Cell("A2").GetValue<string>());
        Assert.Equal(3, tr.Cell("B2").GetValue<int>());
        Assert.Equal(1, tr.Cell("C2").GetValue<int>());
        Assert.Equal(4, tr.Cell("B3").GetValue<int>());
    }

    [Fact]
    public void Build_WritesSubjectAndFeatureRows()
    {
        var bytes = ReportExcel.Build(Sample());
        using var ms = new MemoryStream(bytes);
        using var wb = new XLWorkbook(ms);

        var sj = wb.Worksheet("Môn học");
        Assert.Equal("Toán", sj.Cell("A2").GetValue<string>());
        Assert.Equal(9, sj.Cell("B2").GetValue<int>());

        var fe = wb.Worksheet("Chức năng");
        Assert.Equal("chat · hỏi đáp", fe.Cell("A2").GetValue<string>()); // nhãn chức năng đã dịch
        Assert.Equal(6, fe.Cell("B2").GetValue<int>());
        Assert.Equal(20, fe.Cell("C2").GetValue<int>());
        Assert.Equal("game · tạo game", fe.Cell("A3").GetValue<string>());
    }
}
