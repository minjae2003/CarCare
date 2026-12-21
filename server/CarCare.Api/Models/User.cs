using System;
using System.Collections.Generic;

namespace CarCare.Api.Models;

public partial class User
{
    public int UserId { get; set; }

    public string Email { get; set; } = null!;

    public string PasswordHash { get; set; } = null!;

    public string Name { get; set; } = null!;

    public string Role { get; set; } = null!;

    public string? FcmToken { get; set; }

    public bool? NotifyEnabled { get; set; }

    public DateTime CreatedAt { get; set; }

    public virtual ICollection<Notificationlog> Notificationlogs { get; set; } = new List<Notificationlog>();

    public virtual ICollection<Vehicle> Vehicles { get; set; } = new List<Vehicle>();
}
