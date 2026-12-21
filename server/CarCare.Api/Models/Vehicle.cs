using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Vehicle
{
    public int VehicleId { get; set; }

    public int UserId { get; set; }

    public string Nickname { get; set; } = null!;

    public string Model { get; set; } = null!;

    public int Year { get; set; }

    public string FuelType { get; set; } = null!;

    public int CurrentMileage { get; set; }

    public int? MonthlyAvgKm { get; set; }

    public DateTime CreatedAt { get; set; }

    public Guid ClientId { get; set; }

    public DateTime UpdatedAt { get; set; }

    public virtual ICollection<Maintenancelog> Maintenancelogs { get; set; } = new List<Maintenancelog>();

    public virtual ICollection<Mileagelog> Mileagelogs { get; set; } = new List<Mileagelog>();

    public virtual User User { get; set; } = null!;

    public virtual ICollection<Vehicleitem> Vehicleitems { get; set; } = new List<Vehicleitem>();
}
