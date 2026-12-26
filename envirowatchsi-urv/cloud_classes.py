def cloud_class(percentage):
    if percentage <= 10:
        return "clear"
    if percentage <= 40:
        return "slightly_cloudy"
    if percentage <= 70:
        return "partly_cloudy"
    if percentage < 90:
        return "mostly_cloudy"
    return "cloudy"
