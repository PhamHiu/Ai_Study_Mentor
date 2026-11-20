using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata;

namespace Server_Web_Ai_Study_Mentor.Tests.Infrastructure;

/// <summary>Assert trên model thiết kế EF (<see cref="ModelFactory.CreateDesignModel"/>) — kiểm schema không cần DB.</summary>
internal static class ModelAssert
{
    public static IEntityType Entity<T>(IModel model) =>
        model.FindEntityType(typeof(T)) ?? throw new Xunit.Sdk.XunitException($"Model không có entity {typeof(T).Name}");

    public static void Table(IEntityType entity, string table) => Assert.Equal(table, entity.GetTableName());

    public static IProperty Property(IEntityType entity, string column) =>
        entity.GetProperties().SingleOrDefault(p => p.GetColumnName() == column)
        ?? throw new Xunit.Sdk.XunitException($"{entity.GetTableName()} không có cột {column}");

    /// <summary>
    /// Kiểm 1 cột. <paramref name="type"/> là kiểu PostgreSQL như Npgsql sinh (vd <c>character varying(200)</c>,
    /// <c>timestamp with time zone</c>). <paramref name="defaultValue"/> / <paramref name="defaultSql"/>: null = không kiểm.
    /// </summary>
    public static void Column(IEntityType entity, string column, string type, bool nullable,
        object? defaultValue = null, string? defaultSql = null)
    {
        var p = Property(entity, column);
        Assert.Equal(type, p.GetColumnType());
        Assert.Equal(nullable, p.IsColumnNullable());
        if (defaultValue != null) Assert.Equal(defaultValue, p.GetDefaultValue());
        if (defaultSql != null) Assert.Equal(defaultSql, p.GetDefaultValueSql());
    }

    public static void NoColumn(IEntityType entity, string column) =>
        Assert.DoesNotContain(entity.GetProperties(), p => p.GetColumnName() == column);

    public static void PrimaryKey(IEntityType entity, params string[] columns) =>
        Assert.Equal(columns, entity.FindPrimaryKey()!.Properties.Select(p => p.GetColumnName()));

    public static void UniqueIndex(IEntityType entity, params string[] columns) =>
        Assert.True(FindIndex(entity, columns)?.IsUnique == true,
            $"{entity.GetTableName()} thiếu UNIQUE ({string.Join(", ", columns)})");

    public static void Index(IEntityType entity, params string[] columns) =>
        Assert.True(FindIndex(entity, columns) != null,
            $"{entity.GetTableName()} thiếu index ({string.Join(", ", columns)})");

    public static void ForeignKey(IEntityType entity, string column, string principalTable, DeleteBehavior onDelete)
    {
        var fk = entity.GetForeignKeys().SingleOrDefault(f =>
            f.Properties.Count == 1 && f.Properties[0].GetColumnName() == column)
            ?? throw new Xunit.Sdk.XunitException($"{entity.GetTableName()}.{column} không có FK");
        Assert.Equal(principalTable, fk.PrincipalEntityType.GetTableName());
        Assert.Equal(onDelete, fk.DeleteBehavior);
    }

    /// <summary>5 cột đồng bộ (<c>uid</c>, <c>row_version</c>, <c>sync_seq</c>, <c>is_deleted</c>, <c>deleted_at</c>) — <c>11</c> Mục 2.4.</summary>
    public static void SyncColumns(IEntityType entity)
    {
        Column(entity, "uid", "uuid", nullable: false);
        UniqueIndex(entity, "uid");
        Column(entity, "row_version", "bigint", nullable: false, defaultValue: 1L);
        Column(entity, "sync_seq", "bigint", nullable: false, defaultValue: 0L);
        Assert.Equal(ValueGenerated.OnAddOrUpdate, Property(entity, "sync_seq").ValueGenerated); // trigger 03 gán
        Column(entity, "is_deleted", "boolean", nullable: false, defaultValue: false);
        Column(entity, "deleted_at", "timestamp with time zone", nullable: true);
    }

    private static IIndex? FindIndex(IEntityType entity, string[] columns) =>
        entity.GetIndexes().SingleOrDefault(i => i.Properties.Select(p => p.GetColumnName()).SequenceEqual(columns));
}
