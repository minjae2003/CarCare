using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Maintenanceitem
{
    public int MaintenanceItemId { get; set; }

    public int LogId { get; set; }

    public int ConsumableId { get; set; }

    public Guid ClientId { get; set; }

    public DateTime UpdatedAt { get; set; }

    public virtual Consumable Consumable { get; set; } = null!;

    public virtual Maintenancelog Log { get; set; } = null!;
}
