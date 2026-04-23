package dev.usbharu.myapplication

import dev.usbharu.myapplication.tasks.TaskService
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.rpc.grpc.ktor.server.grpc
import kotlinx.rpc.registerService

const val GRPC_PORT = 9090

fun main() {
    embeddedServer(Netty, port = SERVER_PORT, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module() {
    val service = TaskServiceImpl()

    grpc(port = GRPC_PORT) {
        services {
            registerService<TaskService> { service }
        }
    }

    routing {
        get("/") {
            call.respondText(
                "Ktor: ${Greeting().greet()} — gRPC TaskService on :$GRPC_PORT"
            )
        }
        get("/health") {
            call.respondText("OK")
        }
    }
}
