using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Inspectionlog
{
    public int InspectionId { get; set; }

    public int VehicleItemId { get; set; }

    public DateOnly Date { get; set; }

    public string Result { get; set; } = null!;

    public string? Memo { get; set; }

    public Guid ClientId { get; set; }

    public DateTime UpdatedAt { get; set; }

    public virtual Vehicleitem VehicleItem { get; set; } = null!;
}
