using System;
using System.Collections.Generic;
using Microsoft.EntityFrameworkCore;
using Pomelo.EntityFrameworkCore.MySql.Scaffolding.Internal;

namespace CarCare.Api.Models;

public partial class CarCareContext : DbContext
{
    public CarCareContext()
    {
    }

    public CarCareContext(DbContextOptions<CarCareContext> options)
        : base(options)
    {
    }

    public virtual DbSet<Consumable> Consumables { get; set; }

    public virtual DbSet<Inspectionlog> Inspectionlogs { get; set; }

    public virtual DbSet<Maintenanceitem> Maintenanceitems { get; set; }

    public virtual DbSet<Maintenancelog> Maintenancelogs { get; set; }

    public virtual DbSet<Mileagelog> Mileagelogs { get; set; }

    public virtual DbSet<Notificationlog> Notificationlogs { get; set; }

    public virtual DbSet<User> Users { get; set; }

    public virtual DbSet<Vehicle> Vehicles { get; set; }

    public virtual DbSet<Vehicleitem> Vehicleitems { get; set; }

    public virtual DbSet<VwVehicleitemstatus> VwVehicleitemstatuses { get; set; }

    
    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder
            .UseCollation("utf8mb4_0900_ai_ci")
            .HasCharSet("utf8mb4");

        modelBuilder.Entity<Consumable>(entity =>
        {
            entity.HasKey(e => e.ConsumableId).HasName("PRIMARY");

            entity.ToTable("consumable");

            entity.HasIndex(e => e.Name, "UQ_Consumable_Name").IsUnique();

            entity.Property(e => e.FuelTypes).HasMaxLength(50);
            entity.Property(e => e.IsActive)
                .IsRequired()
                .HasDefaultValueSql("'1'");
            entity.Property(e => e.ManageType).HasMaxLength(10);
            entity.Property(e => e.Name).HasMaxLength(50);
            entity.Property(e => e.ReplaceRule).HasMaxLength(100);
        });

        modelBuilder.Entity<Inspectionlog>(entity =>
        {
            entity.HasKey(e => e.InspectionId).HasName("PRIMARY");

            entity.ToTable("inspectionlog");

            entity.HasIndex(e => new { e.VehicleItemId, e.Date }, "IX_InspectionLog_Item_Date").IsDescending(false, true);

            entity.HasIndex(e => e.UpdatedAt, "IX_InspectionLog_UpdatedAt");

            entity.HasIndex(e => e.ClientId, "UQ_InspectionLog_ClientId").IsUnique();

            entity.Property(e => e.ClientId).HasDefaultValueSql("uuid()");
            entity.Property(e => e.Memo).HasMaxLength(255);
            entity.Property(e => e.Result).HasMaxLength(10);
            entity.Property(e => e.UpdatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");

            entity.HasOne(d => d.VehicleItem).WithMany(p => p.Inspectionlogs)
                .HasForeignKey(d => d.VehicleItemId)
                .HasConstraintName("FK_InspectionLog_VehicleItem");
        });

        modelBuilder.Entity<Maintenanceitem>(entity =>
        {
            entity.HasKey(e => e.MaintenanceItemId).HasName("PRIMARY");

            entity.ToTable("maintenanceitem");

            entity.HasIndex(e => e.ConsumableId, "FK_MaintenanceItem_Consumable");

            entity.HasIndex(e => e.ClientId, "UQ_MaintenanceItem_ClientId").IsUnique();

            entity.HasIndex(e => new { e.LogId, e.ConsumableId }, "UQ_MaintenanceItem_Log_Consumable").IsUnique();

            entity.Property(e => e.ClientId).HasDefaultValueSql("uuid()");
            entity.Property(e => e.UpdatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");

            entity.HasOne(d => d.Consumable).WithMany(p => p.Maintenanceitems)
                .HasForeignKey(d => d.ConsumableId)
                .OnDelete(DeleteBehavior.ClientSetNull)
                .HasConstraintName("FK_MaintenanceItem_Consumable");

            entity.HasOne(d => d.Log).WithMany(p => p.Maintenanceitems)
                .HasForeignKey(d => d.LogId)
                .HasConstraintName("FK_MaintenanceItem_Log");
        });

        modelBuilder.Entity<Maintenancelog>(entity =>
        {
            entity.HasKey(e => e.LogId).HasName("PRIMARY");

            entity.ToTable("maintenancelog");

            entity.HasIndex(e => e.UpdatedAt, "IX_MaintenanceLog_UpdatedAt");

            entity.HasIndex(e => new { e.VehicleId, e.Date }, "IX_MaintenanceLog_Vehicle_Date").IsDescending(false, true);

            entity.HasIndex(e => e.ClientId, "UQ_MaintenanceLog_ClientId").IsUnique();

            entity.Property(e => e.ClientId).HasDefaultValueSql("uuid()");
            entity.Property(e => e.Memo).HasMaxLength(255);
            entity.Property(e => e.ReceiptUrl).HasMaxLength(255);
            entity.Property(e => e.ShopName).HasMaxLength(50);
            entity.Property(e => e.UpdatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");

            entity.HasOne(d => d.Vehicle).WithMany(p => p.Maintenancelogs)
                .HasForeignKey(d => d.VehicleId)
                .HasConstraintName("FK_MaintenanceLog_Vehicle");
        });

        modelBuilder.Entity<Mileagelog>(entity =>
        {
            entity.HasKey(e => e.MileageLogId).HasName("PRIMARY");

            entity.ToTable("mileagelog");

            entity.HasIndex(e => e.UpdatedAt, "IX_MileageLog_UpdatedAt");

            entity.HasIndex(e => new { e.VehicleId, e.RecordedAt }, "IX_MileageLog_Vehicle_Recorded").IsDescending(false, true);

            entity.HasIndex(e => e.ClientId, "UQ_MileageLog_ClientId").IsUnique();

            entity.Property(e => e.ClientId).HasDefaultValueSql("uuid()");
            entity.Property(e => e.RecordedAt).HasColumnType("datetime(3)");
            entity.Property(e => e.UpdatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");

            entity.HasOne(d => d.Vehicle).WithMany(p => p.Mileagelogs)
                .HasForeignKey(d => d.VehicleId)
                .HasConstraintName("FK_MileageLog_Vehicle");
        });

        modelBuilder.Entity<Notificationlog>(entity =>
        {
            entity.HasKey(e => e.NotificationId).HasName("PRIMARY");

            entity.ToTable("notificationlog");

            entity.HasIndex(e => e.UserId, "FK_NotificationLog_User");

            entity.HasIndex(e => new { e.VehicleItemId, e.SentAt }, "IX_NotificationLog_Item_Sent").IsDescending(false, true);

            entity.Property(e => e.Message).HasMaxLength(255);
            entity.Property(e => e.SentAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");
            entity.Property(e => e.Status).HasMaxLength(10);

            entity.HasOne(d => d.User).WithMany(p => p.Notificationlogs)
                .HasForeignKey(d => d.UserId)
                .HasConstraintName("FK_NotificationLog_User");

            entity.HasOne(d => d.VehicleItem).WithMany(p => p.Notificationlogs)
                .HasForeignKey(d => d.VehicleItemId)
                .HasConstraintName("FK_NotificationLog_VehicleItem");
        });

        modelBuilder.Entity<User>(entity =>
        {
            entity.HasKey(e => e.UserId).HasName("PRIMARY");

            entity.ToTable("user");

            entity.HasIndex(e => e.Email, "UQ_User_Email").IsUnique();

            entity.Property(e => e.CreatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");
            entity.Property(e => e.Email).HasMaxLength(100);
            entity.Property(e => e.FcmToken).HasMaxLength(255);
            entity.Property(e => e.Name).HasMaxLength(30);
            entity.Property(e => e.NotifyEnabled)
                .IsRequired()
                .HasDefaultValueSql("'1'");
            entity.Property(e => e.PasswordHash).HasMaxLength(255);
            entity.Property(e => e.Role)
                .HasMaxLength(10)
                .HasDefaultValueSql("'USER'");
        });

        modelBuilder.Entity<Vehicle>(entity =>
        {
            entity.HasKey(e => e.VehicleId).HasName("PRIMARY");

            entity.ToTable("vehicle");

            entity.HasIndex(e => e.UserId, "FK_Vehicle_User");

            entity.HasIndex(e => e.UpdatedAt, "IX_Vehicle_UpdatedAt");

            entity.HasIndex(e => e.ClientId, "UQ_Vehicle_ClientId").IsUnique();

            entity.Property(e => e.ClientId).HasDefaultValueSql("uuid()");
            entity.Property(e => e.CreatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");
            entity.Property(e => e.FuelType).HasMaxLength(10);
            entity.Property(e => e.Model).HasMaxLength(50);
            entity.Property(e => e.Nickname).HasMaxLength(30);
            entity.Property(e => e.UpdatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");

            entity.HasOne(d => d.User).WithMany(p => p.Vehicles)
                .HasForeignKey(d => d.UserId)
                .HasConstraintName("FK_Vehicle_User");
        });

        modelBuilder.Entity<Vehicleitem>(entity =>
        {
            entity.HasKey(e => e.VehicleItemId).HasName("PRIMARY");

            entity.ToTable("vehicleitem");

            entity.HasIndex(e => e.ConsumableId, "FK_VehicleItem_Consumable");

            entity.HasIndex(e => e.UpdatedAt, "IX_VehicleItem_UpdatedAt");

            entity.HasIndex(e => e.ClientId, "UQ_VehicleItem_ClientId").IsUnique();

            entity.HasIndex(e => new { e.VehicleId, e.ConsumableId }, "UQ_VehicleItem_Vehicle_Consumable").IsUnique();

            entity.Property(e => e.ClientId).HasDefaultValueSql("uuid()");
            entity.Property(e => e.UpdatedAt)
                .HasDefaultValueSql("CURRENT_TIMESTAMP(3)")
                .HasColumnType("datetime(3)");

            entity.HasOne(d => d.Consumable).WithMany(p => p.Vehicleitems)
                .HasForeignKey(d => d.ConsumableId)
                .OnDelete(DeleteBehavior.ClientSetNull)
                .HasConstraintName("FK_VehicleItem_Consumable");

            entity.HasOne(d => d.Vehicle).WithMany(p => p.Vehicleitems)
                .HasForeignKey(d => d.VehicleId)
                .HasConstraintName("FK_VehicleItem_Vehicle");
        });

        modelBuilder.Entity<VwVehicleitemstatus>(entity =>
        {
            entity
                .HasNoKey()
                .ToView("vw_vehicleitemstatus");

            entity.Property(e => e.ConsumableId).HasDefaultValueSql("'0'");
            entity.Property(e => e.ConsumableName).HasMaxLength(50);
            entity.Property(e => e.ManageType).HasMaxLength(10);
            entity.Property(e => e.Nickname).HasMaxLength(30);
            entity.Property(e => e.RemainingPercent).HasPrecision(17, 1);
            entity.Property(e => e.Status).HasMaxLength(10);
            entity.Property(e => e.VehicleId).HasDefaultValueSql("'0'");
            entity.Property(e => e.VehicleItemId).HasDefaultValueSql("'0'");
        });

        OnModelCreatingPartial(modelBuilder);
    }

    partial void OnModelCreatingPartial(ModelBuilder modelBuilder);
}
