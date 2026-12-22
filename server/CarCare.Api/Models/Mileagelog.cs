using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Mileagelog
{
    public int MileageLogId { get; set; }

    public int VehicleId { get; set; }

    public DateTime RecordedAt { get; set; }

    public int Mileage { get; set; }

    public Guid ClientId { get; set; }

    public DateTime UpdatedAt { get; set; }

    public virtual Vehicle Vehicle { get; set; } = null!;
}
