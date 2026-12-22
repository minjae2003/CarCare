using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Maintenancelog
{
    public int LogId { get; set; }

    public int VehicleId { get; set; }

    public DateOnly Date { get; set; }

    public int Mileage { get; set; }

    public int? Cost { get; set; }

    public string? ShopName { get; set; }

    public string? Memo { get; set; }

    public string? ReceiptUrl { get; set; }

    public Guid ClientId { get; set; }

    public DateTime UpdatedAt { get; set; }

    public virtual ICollection<Maintenanceitem> Maintenanceitems { get; set; } = new List<Maintenanceitem>();

    public virtual Vehicle Vehicle { get; set; } = null!;
}
