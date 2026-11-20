using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;
using Server_Web_Ai_Study_Mentor.MentorDB.Entities;

namespace Server_Web_Ai_Study_Mentor.MentorDB;

/// <summary>Cấu hình chung 5 cột đồng bộ cho mọi bảng đồng bộ (dùng trong <see cref="MentorDbContext"/>).</summary>
public static class SyncRowModelBuilderExtensions
{
    public static EntityTypeBuilder<T> ConfigureSyncColumns<T>(this EntityTypeBuilder<T> e) where T : class, ISyncRow
    {
        e.HasIndex(x => x.Uid).IsUnique();
        e.Property(x => x.RowVersion).HasDefaultValue(1L);
        // Trigger 03 gán sync_seq ⇒ EF không gửi giá trị, đọc lại sau khi lưu. Default 0 để INSERT không lỗi khi chưa chạy 03.
        e.Property(x => x.SyncSeq).HasDefaultValue(0L).ValueGeneratedOnAddOrUpdate();
        e.Property(x => x.IsDeleted).HasDefaultValue(false);
        return e;
    }
}
