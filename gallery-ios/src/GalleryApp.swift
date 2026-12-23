import SwiftUI
import UIKit
import KotlinModules

struct GalleryView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

@main
struct GalleryApp: SwiftUI.App {
    // KitePlot has a class with the name Scene too.
    var body: some SwiftUI.Scene {
        WindowGroup {
            GalleryView().ignoresSafeArea()
        }
    }
}
