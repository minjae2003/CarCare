using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Consumable
{
    public int ConsumableId { get; set; }

    public string Name { get; set; } = null!;

    public string ManageType { get; set; } = null!;

    public int? DefaultKm { get; set; }

    public int? DefaultMonths { get; set; }

    public string FuelTypes { get; set; } = null!;

    public string? ReplaceRule { get; set; }

    public bool? IsActive { get; set; }

    public virtual ICollection<Maintenanceitem> Maintenanceitems { get; set; } = new List<Maintenanceitem>();

    public virtual ICollection<Vehicleitem> Vehicleitems { get; set; } = new List<Vehicleitem>();
}
