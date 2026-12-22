using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class Notificationlog
{
    public int NotificationId { get; set; }

    public int UserId { get; set; }

    public int VehicleItemId { get; set; }

    public DateTime SentAt { get; set; }

    public string Message { get; set; } = null!;

    public string Status { get; set; } = null!;

    public virtual User User { get; set; } = null!;

    public virtual Vehicleitem VehicleItem { get; set; } = null!;
}
