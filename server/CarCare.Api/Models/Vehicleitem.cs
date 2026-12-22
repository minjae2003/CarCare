using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Vehicleitem
{
    public int VehicleItemId { get; set; }

    public int VehicleId { get; set; }

    public int ConsumableId { get; set; }

    public int? CycleKm { get; set; }

    public int? CycleMonths { get; set; }

    public int? LastReplacedKm { get; set; }

    public DateOnly? LastReplacedDate { get; set; }

    public Guid ClientId { get; set; }

    public DateTime UpdatedAt { get; set; }

    public virtual Consumable Consumable { get; set; } = null!;

    public virtual ICollection<Inspectionlog> Inspectionlogs { get; set; } = new List<Inspectionlog>();

    public virtual ICollection<Notificationlog> Notificationlogs { get; set; } = new List<Notificationlog>();

    public virtual Vehicle Vehicle { get; set; } = null!;
}
