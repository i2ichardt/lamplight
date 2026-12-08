import { createFileRoute } from "@tanstack/react-router";
import { LamplightApp } from "@/components/lamplight/app";

export const Route = createFileRoute("/")({ component: LamplightApp });
