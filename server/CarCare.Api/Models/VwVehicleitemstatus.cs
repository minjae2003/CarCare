using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class VwVehicleitemstatus
{
    public int? VehicleItemId { get; set; }

    public int? VehicleId { get; set; }

    public int? UserId { get; set; }

    public string? Nickname { get; set; }

    public int? ConsumableId { get; set; }

    public string? ConsumableName { get; set; }

    public string? ManageType { get; set; }

    public long? CycleKm { get; set; }

    public long? CycleMonths { get; set; }

    public int? LastReplacedKm { get; set; }

    public DateOnly? LastReplacedDate { get; set; }

    public decimal? RemainingPercent { get; set; }

    public DateOnly? ExpectedDate { get; set; }

    public string? Status { get; set; }

    public DateOnly? LastInspectionDate { get; set; }
}
