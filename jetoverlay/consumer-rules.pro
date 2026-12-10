# R8 rules that apps using JetOverlay get automatically.
#
# None are needed. The library uses no reflection, and every class Android creates by name (OverlayService) is
# declared in the library's manifest, so the build keeps it on its own. Apps' R8 can therefore remove and shorten
# whatever of the library they do not use.
