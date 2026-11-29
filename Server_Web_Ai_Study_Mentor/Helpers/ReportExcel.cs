using ClosedXML.Excel;
using Server_Web_Ai_Study_Mentor.Models;

namespace Server_Web_Ai_Study_Mentor.Helpers;

/// <summary>Xuất báo cáo thống kê ra file Excel (.xlsx) nhiều trang tính.</summary>
public static class ReportExcel
{
    private static readonly XLColor Teal = XLColor.FromArgb(0x0E, 0x7C, 0x66);
    private static readonly XLColor HeadInk = XLColor.White;

    private static string FeatLabel(string f) => f switch
    {
        "chat" => "chat · hỏi đáp",
        "image_extract" => "image_extract · đọc ảnh",
        "image_gen" => "image_gen · tạo ảnh",
        "assist" => "assist · gọi phụ",
        "game" => "game · tạo game",
        "practice" => "practice · luyện tập",
        "enhance" => "enhance · giải thích",
        "insight" => "insight · nhận xét",
        _ => f
    };

    public static byte[] Build(ReportVm vm)
    {
        using var wb = new XLWorkbook();

        var ov = wb.Worksheets.Add("Tổng quan");
        ov.Cell("A1").Value = "Báo cáo & thống kê";
        ov.Cell("A1").Style.Font.SetBold().Font.FontSize = 15;
        ov.Cell("A2").Value = $"Khoảng thời gian: {vm.RangeLabel}";
        ov.Cell("A3").Value = $"Nguồn: {(vm.Live ? "Cơ sở dữ liệu" : "Giao diện mẫu")}";
        ov.Cell("A4").Value = $"Xuất lúc: {DateTime.Now:dd/MM/yyyy HH:mm}";
        ov.Range("A2:A4").Style.Font.FontColor = XLColor.Gray;

        var kpis = new (string, long)[]
        {
            ("Người dùng mới", vm.NewUsers),
            ("Câu hỏi đã hỏi", vm.Questions),
            ("Game đã tạo", vm.Games),
            ("Người dùng hoạt động", vm.ActiveUsers),
        };
        ov.Cell("A6").Value = "Chỉ số";
        ov.Cell("B6").Value = "Giá trị";
        HeaderRow(ov.Range("A6:B6"));
        for (int i = 0; i < kpis.Length; i++)
        {
            ov.Cell(7 + i, 1).Value = kpis[i].Item1;
            ov.Cell(7 + i, 2).Value = kpis[i].Item2;
            ov.Cell(7 + i, 2).Style.NumberFormat.Format = "#,##0";
        }
        ov.Columns("A:B").AdjustToContents();

        var tr = wb.Worksheets.Add("Xu hướng");
        tr.Cell("A1").Value = "Thời điểm";
        tr.Cell("B1").Value = "Hỏi đáp AI";
        tr.Cell("C1").Value = "Game & luyện tập";
        HeaderRow(tr.Range("A1:C1"));
        for (int i = 0; i < vm.Trend.Count; i++)
        {
            var p = vm.Trend[i];
            tr.Cell(2 + i, 1).Value = p.Label;
            tr.Cell(2 + i, 2).Value = p.Chat;
            tr.Cell(2 + i, 3).Value = p.Game;
        }
        tr.Columns("A:C").AdjustToContents();

        var sj = wb.Worksheets.Add("Môn học");
        sj.Cell("A1").Value = "Môn học";
        sj.Cell("B1").Value = "Số người quan tâm";
        HeaderRow(sj.Range("A1:B1"));
        for (int i = 0; i < vm.Subjects.Count; i++)
        {
            sj.Cell(2 + i, 1).Value = vm.Subjects[i].Subject;
            sj.Cell(2 + i, 2).Value = vm.Subjects[i].Count;
        }
        sj.Columns("A:B").AdjustToContents();

        var fe = wb.Worksheets.Add("Chức năng");
        fe.Cell("A1").Value = "Chức năng";
        fe.Cell("B1").Value = "Người dùng";
        fe.Cell("C1").Value = "Lượt gọi";
        HeaderRow(fe.Range("A1:C1"));
        for (int i = 0; i < vm.Features.Count; i++)
        {
            var f = vm.Features[i];
            fe.Cell(2 + i, 1).Value = FeatLabel(f.Feature);
            fe.Cell(2 + i, 2).Value = f.Users;
            fe.Cell(2 + i, 3).Value = f.Calls;
        }
        fe.Columns("A:C").AdjustToContents();

        using var ms = new MemoryStream();
        wb.SaveAs(ms);
        return ms.ToArray();
    }

    private static void HeaderRow(IXLRange r)
    {
        r.Style.Font.SetBold().Font.FontColor = HeadInk;
        r.Style.Fill.BackgroundColor = Teal;
    }
}
